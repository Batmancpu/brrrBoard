package helium314.keyboard.latin.brain

import android.content.Context
import android.util.Log
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.utils.SwipeDiagnostics
import helium314.keyboard.latin.utils.SwipeTestSession
import org.futo.ml.inference.SwipeDecoder
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs

/** In-memory adapter for the APK-bundled FUTO Swipe decoder. */
internal class FutoSwipeRuntime {
    private data class Models(val encoder:String,val decoder:String,val lm:String,val vocab:String)
    private data class State(val engine:SwipeDecoder,val trie:Long)
    private data class Layout(val cx:FloatArray,val cy:FloatArray)
    private val lock=Any()
    private val preparationLock=Any()
    private var generation=0L
    private var preparing = -1L
    fun beginPreparation(): Long? = synchronized(lock) {
        if (state != null || preparing == generation) null else generation.also { preparing = it }
    }
    fun finishPreparation(ticket: Long) {
        synchronized(lock) { if (preparing == ticket) preparing = -1L }
    }
    private fun current(ticket: Long): Boolean = synchronized(lock) { generation == ticket && state == null }
    @Volatile private var state:State?=null
    private val layouts = WeakHashMap<Keyboard, Layout?>()

    /** The dictionary snapshot is taken under its lifecycle lock by the caller.
     * Native initialization and asset copying happen off the input and dictionary locks. */
    fun prepare(context:Context, words: Array<String>, frequencies: IntArray, ticket: Long) {
        synchronized(preparationLock) {
            if (!current(ticket)) return
            SwipeDiagnostics.recordFuto(context, "initializing")
            var trie=0L
            var engine:SwipeDecoder?=null
            try {
                if(words.isEmpty() || words.size != frequencies.size) {
                    SwipeDiagnostics.recordFuto(context, "no_swipe_words_in_dictionary")
                    return
                }
                val models=installModels(context.applicationContext)
                trie=FutoSwipeTrie.create(words, frequencies, QWERTY)
                if(trie==0L) {
                    SwipeDiagnostics.recordFuto(context, "dictionary_trie_creation_failed")
                    return
                }
                if (!current(ticket)) return
                SwipeDecoder.installCaseMappingFor(models.vocab)
                val created=SwipeDecoder(models.encoder,models.decoder,1,BEAM_WIDTH,TOP_K,true,"f",models.lm,models.vocab)
                engine=created
                if(!created.setMode(tries=longArrayOf(trie))) {
                    SwipeDiagnostics.recordFuto(context, "decoder_rejected_dictionary")
                    return
                }
                synchronized(lock) {
                    if (generation == ticket && state == null) {
                        state=State(created,trie)
                        engine=null
                        trie=0L
                        SwipeDiagnostics.recordFuto(context, "ready")
                    }
                }
            } catch(e:Exception) {
                SwipeDiagnostics.recordFuto(context, "initialization_failed", e)
                Log.e(TAG,"FUTO Swipe initialization failed; existing gesture path remains active",e)
            } catch(e:LinkageError) {
                SwipeDiagnostics.recordFuto(context, "native_decoder_unavailable", e)
                Log.e(TAG,"FUTO Swipe library unavailable; existing gesture path remains active",e)
            } finally {
                runCatching { engine?.close() }
                if (trie != 0L) FutoSwipeTrie.destroy(trie)
            }
        }
    }

    fun decode(pointers:InputPointers,keyboard:Keyboard,ngramContext:NgramContext,useContext:Boolean):List<String>? {
        // Do not block the geometric fallback while the model is warming.
        if (state == null) {
            SwipeTestSession.keyboardEvent("futo_not_ready", "")
            return null
        }
        return synchronized(lock) {
            val current = state ?: return@synchronized null
            decode(current, pointers, keyboard, ngramContext, useContext)
        }
    }

    private fun decode(current: State, pointers: InputPointers, keyboard: Keyboard,
                       ngramContext: NgramContext, useContext: Boolean): List<String>? {
        if (!layouts.containsKey(keyboard)) layouts[keyboard] = layout(keyboard)
        val layout = layouts[keyboard] ?: run {
            SwipeTestSession.keyboardEvent("futo_layout_ineligible", "")
            return null
        }
        val count=pointers.pointerSize
        if(count !in 2..MAX_POINTS)return null
        val ids=pointers.pointerIds
        if (ids.size < count) return null
        for (index in 1 until count) if (ids[index] != ids[0]) return null
        val rawX=pointers.xCoordinates;val rawY=pointers.yCoordinates;val rawT=pointers.times
        if(rawX.size<count||rawY.size<count||rawT.size<count)return null
        val width=keyboard.mOccupiedWidth;val height=keyboard.mOccupiedHeight
        if(width<=0||height<=0)return null
        val first=rawT[0]
        val x=FloatArray(count){(rawX[it].toFloat()/width).coerceIn(0f,1f)}
        val y=FloatArray(count){(rawY[it].toFloat()/height).coerceIn(0f,1f)}
        val t=FloatArray(count);var last=0
        for(i in 0 until count){last=(rawT[i]-first).coerceAtLeast(last);t[i]=last.toFloat()}
        val words=if(useContext) ngramContext.extractPrevWordsContext().split(Regex("\\s+"))
            .filter{it.matches(CONTEXT_WORD)}.takeLast(3).map{it.lowercase(Locale.ROOT)} else emptyList()
        return try {
            if(!current.engine.setMode(letters=QWERTY,cx=layout.cx,cy=layout.cy,tries=longArrayOf(current.trie)))return null
            current.engine.setContext(words)
            try {
                val candidates = current.engine.recognize(x,y,t,topK=TOP_K,beamWidth=BEAM_WIDTH)
                    .asSequence().map{it.word.lowercase(Locale.ROOT)}
                    .filter{ CANDIDATE_WORD.matches(it) }
                    .distinct().take(TOP_K).toList().ifEmpty{null}
                SwipeDiagnostics.recordFutoOutcome(candidates != null)
                candidates
            } finally { current.engine.clearContext() }
        } catch(e:Exception) {
            SwipeDiagnostics.recordFutoDecodeFailure(e)
            Log.e(TAG,"FUTO Swipe decoding failed; existing gesture path remains active",e);null
        } catch(e:LinkageError) {
            SwipeDiagnostics.recordFutoDecodeFailure(e)
            Log.e(TAG,"FUTO Swipe native decoder unavailable; existing gesture path remains active",e);null
        }
    }

    fun reset() {
        synchronized(lock) {
            generation++
            preparing = -1L
            val old = state
            state = null
            layouts.clear()
            if (old != null) {
                runCatching { old.engine.close() }
                FutoSwipeTrie.destroy(old.trie)
            }
        }
    }

    private fun installModels(context:Context):Models {
        val root=File(context.cacheDir,CACHE_DIR)
        val encoder=copy(context,"honorable_sturgeon/model_fp32.pte",root)
        copy(context,"honorable_sturgeon/metadata.json",root)
        val decoder=copy(context,"magic_macaw/model_fp32.pte",root)
        copy(context,"magic_macaw/metadata.json",root)
        val lm=copy(context,"chosen_planarian/context_lm.pte",root)
        copy(context,"chosen_planarian/metadata.json",root)
        val vocab=copy(context,"chosen_planarian/vocab.txt",root)
        copy(context,"scoring.json",root)
        return Models(encoder.absolutePath,decoder.absolutePath,lm.absolutePath,vocab.absolutePath)
    }

    private fun copy(context:Context,path:String,root:File):File {
        val target=File(root,path)
        if(target.isFile&&target.length()>0)return target
        val parent=target.parentFile?:throw IOException("FUTO model path unavailable")
        if(!parent.exists()&&!parent.mkdirs())throw IOException("Could not create FUTO model cache")
        val temp=File(target.absolutePath+".tmp");temp.delete()
        context.assets.open("$ASSET_ROOT/$path").use{input->temp.outputStream().use{input.copyTo(it)}}
        if(temp.length()==0L){temp.delete();throw IOException("Packaged FUTO model is empty")}
        if(target.exists()&&!target.delete()){temp.delete();throw IOException("Could not replace FUTO model")}
        if(!temp.renameTo(target)){temp.delete();throw IOException("Could not publish FUTO model")}
        return target
    }

    private fun layout(keyboard:Keyboard):Layout? {
        if(keyboard.mOccupiedWidth<=0||keyboard.mOccupiedHeight<=0)return null
        val keys = keyboard.sortedKeys.filter { key ->
            key.code in 'a'.code..'z'.code || key.code in 'A'.code..'Z'.code
        }
        if(keys.size!=26)return null
        val avg=keys.map{it.height.toFloat()}.average().toFloat()
        val rows=mutableListOf<MutableList<Key>>()
        for(key in keys.sortedWith(compareBy<Key>{it.y+it.height/2}.thenBy{it.x})){
            val row=rows.lastOrNull()
            val center=row?.map{it.y+it.height/2}?.average()?.toFloat()
            if(row==null||center==null||abs(key.y+key.height/2-center)>avg*.55f)rows.add(mutableListOf(key)) else row.add(key)
        }
        if(rows.size!=3||rows.map{r->r.sortedBy{it.x}.joinToString(""){it.code.toChar().lowercaseChar().toString()}}!=ROWS)return null
        val byChar=keys.associateBy{it.code.toChar().lowercaseChar()}
        if(byChar.size!=26||!byChar.keys.containsAll(QWERTY.toSet()))return null
        return Layout(
            FloatArray(QWERTY.length){i->val k=byChar.getValue(QWERTY[i]);((k.x+k.width/2f)/keyboard.mOccupiedWidth).coerceIn(0f,1f)},
            FloatArray(QWERTY.length){i->val k=byChar.getValue(QWERTY[i]);((k.y+k.height/2f)/keyboard.mOccupiedHeight).coerceIn(0f,1f)}
        )
    }

    private companion object {
        const val TAG="FutoSwipeRuntime"
        const val ASSET_ROOT="futo-swipe"
        const val CACHE_DIR="futo-swipe-models-planarian"
        const val TOP_K=4
        const val BEAM_WIDTH=300
        const val MAX_POINTS=2048
        const val QWERTY="qwertyuiopasdfghjklzxcvbnm"
        val ROWS=listOf("qwertyuiop","asdfghjkl","zxcvbnm")
        val CONTEXT_WORD=Regex("[A-Za-z]+")
        val CANDIDATE_WORD=Regex("[a-z]+(?:'[a-z]+)*")
    }
}
