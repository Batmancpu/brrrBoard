#include <jni.h>
#include <algorithm>
#include <array>
#include <cstdint>
#include <limits>
#include <new>
#include <string>
#include <utility>
#include <vector>
#include "itrie.h"

namespace {
struct Node { uint32_t parent=0,first_child=0,next_sibling=0; uint16_t depth=0; uint8_t char_index=0,frequency=1; bool word=false; };
struct CompactTrie {
    ITrie interface{}; std::string alphabet; std::array<int16_t,128> char_to_index{}; std::vector<Node> nodes;
    explicit CompactTrie(std::string chars):alphabet(std::move(chars)){
        char_to_index.fill(-1);
        for(size_t i=0;i<alphabet.size()&&i<128;++i)char_to_index[static_cast<unsigned char>(alphabet[i])]=static_cast<int16_t>(i);
        nodes.emplace_back();interface.userdata=this;interface.vtable=&kVTable;
    }
    bool insert(const char*text,uint8_t freq){
        uint32_t id=0;bool saw=false;
        for(const unsigned char*p=reinterpret_cast<const unsigned char*>(text);*p;++p){
            const unsigned char raw=*p;
            if(raw>=128||!((raw>='a'&&raw<='z')||(raw>='A'&&raw<='Z')))return false;
            const unsigned char c=(raw>='A'&&raw<='Z')?raw+('a'-'A'):raw;
            const int16_t idx=char_to_index[c];
            if(idx<0)return false;
            saw=true;uint32_t child=nodes[id].first_child;
            while(child&&nodes[child].char_index!=static_cast<uint8_t>(idx))child=nodes[child].next_sibling;
            if(!child){
                if(nodes.size()>=std::numeric_limits<uint32_t>::max())return false;
                Node fresh;fresh.parent=id;fresh.depth=static_cast<uint16_t>(std::min<size_t>(nodes[id].depth+1,std::numeric_limits<uint16_t>::max()));fresh.char_index=static_cast<uint8_t>(idx);fresh.next_sibling=nodes[id].first_child;
                child=static_cast<uint32_t>(nodes.size());nodes.push_back(fresh);nodes[id].first_child=child;
            }
            id=child;
        }
        if(!saw)return false;nodes[id].word=true;nodes[id].frequency=std::max(nodes[id].frequency,freq);return true;
    }
    static const ITrieVTable kVTable;static CompactTrie*from(void*u){return static_cast<CompactTrie*>(u);}
    static int numChars(void*u){return static_cast<int>(from(u)->alphabet.size());}
    static TrieId root(void*){return 0;}
    static int charIdx(void*u,TrieId id){auto*t=from(u);return id<t->nodes.size()&&id?t->nodes[id].char_index:-1;}
    static uint32_t childCount(void*u,TrieId id){auto*t=from(u);if(id>=t->nodes.size())return 0;uint32_t n=0;for(uint32_t c=t->nodes[id].first_child;c;c=t->nodes[c].next_sibling)++n;return n;}
    static TrieId childAt(void*u,TrieId id,uint32_t n){auto*t=from(u);if(id>=t->nodes.size())return 0;uint32_t c=t->nodes[id].first_child;while(c&&n-- >0)c=t->nodes[c].next_sibling;return c;}
    static bool isWord(void*u,TrieId id){auto*t=from(u);return id<t->nodes.size()&&t->nodes[id].word;}
    static float frequency(void*u,TrieId id){auto*t=from(u);return id<t->nodes.size()?t->nodes[id].frequency:1.0f;}
    static uint16_t depth(void*u,TrieId id){auto*t=from(u);return id<t->nodes.size()?t->nodes[id].depth:0;}
    static const char*word(void*u,TrieId id){
        auto*t=from(u);thread_local std::string result;result.clear();if(id>=t->nodes.size())return result.c_str();
        const uint16_t len=t->nodes[id].depth;result.resize(len);uint32_t cur=id;
        while(cur&&cur<t->nodes.size()){const Node&n=t->nodes[cur];if(!n.depth||n.depth>len)break;result[n.depth-1]=t->alphabet[n.char_index];cur=n.parent;}
        return result.c_str();
    }
    static void endSearch(void*){}
};
const ITrieVTable CompactTrie::kVTable={&CompactTrie::numChars,&CompactTrie::root,&CompactTrie::charIdx,&CompactTrie::childCount,&CompactTrie::childAt,&CompactTrie::isWord,&CompactTrie::frequency,&CompactTrie::depth,&CompactTrie::word,&CompactTrie::endSearch};
}
extern "C" JNIEXPORT jlong JNICALL Java_helium314_keyboard_latin_brain_FutoSwipeTrie_create(JNIEnv*env,jclass,jobjectArray words,jintArray freqs,jstring letters){
    if(!words||!freqs||!letters)return 0;const jsize count=env->GetArrayLength(words);if(count!=env->GetArrayLength(freqs))return 0;
    const char*alpha=env->GetStringUTFChars(letters,nullptr);if(!alpha)return 0;CompactTrie*trie=nullptr;
    try{
        trie=new CompactTrie(std::string(alpha));env->ReleaseStringUTFChars(letters,alpha);alpha=nullptr;
        if(trie->alphabet.empty()||trie->alphabet.size()>64){delete trie;return 0;}
        jint*values=env->GetIntArrayElements(freqs,nullptr);if(!values){delete trie;return 0;}
        for(jsize i=0;i<count;++i){auto s=static_cast<jstring>(env->GetObjectArrayElement(words,i));if(!s)continue;const char*w=env->GetStringUTFChars(s,nullptr);if(w){int f=std::max(1,std::min(255,static_cast<int>(values[i])));trie->insert(w,static_cast<uint8_t>(f));env->ReleaseStringUTFChars(s,w);}env->DeleteLocalRef(s);}
        env->ReleaseIntArrayElements(freqs,values,JNI_ABORT);return static_cast<jlong>(reinterpret_cast<uintptr_t>(&trie->interface));
    }catch(const std::bad_alloc&){if(alpha)env->ReleaseStringUTFChars(letters,alpha);delete trie;return 0;}
    catch(...){if(alpha)env->ReleaseStringUTFChars(letters,alpha);delete trie;return 0;}
}
extern "C" JNIEXPORT void JNICALL Java_helium314_keyboard_latin_brain_FutoSwipeTrie_destroy(JNIEnv*,jclass,jlong h){
    if(!h)return;auto*api=reinterpret_cast<ITrie*>(static_cast<uintptr_t>(h));delete static_cast<CompactTrie*>(api->userdata);
}
