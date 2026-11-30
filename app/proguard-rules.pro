# Keep native methods
-keepclassmembers class * {
    native <methods>;
}

# Keep classes that are used as a parameter type of methods that are also marked as keep
# to preserve changing those methods' signature.
-keep class helium314.keyboard.latin.dictionary.Dictionary
-keep class helium314.keyboard.latin.NgramContext
-keep class helium314.keyboard.latin.makedict.ProbabilityInfo

# after upgrading to gradle 8, stack traces contain "unknown source"
-keepattributes SourceFile,LineNumberTable
-dontobfuscate

# The LatinIME decoder registers these by their AOSP names, including the
# personalization record whose fields are looked up directly from JNI.
-keep class com.android.inputmethod.latin.BinaryDictionary { native <methods>; }
-keep class com.android.inputmethod.latin.DicTraverseSession { native <methods>; }
-keep class com.android.inputmethod.latin.utils.BinaryDictionaryUtils { native <methods>; }
-keep class com.android.inputmethod.keyboard.ProximityInfo { native <methods>; }
-keep class com.android.inputmethod.latin.utils.WordInputEventForPersonalization { *; }
# FUTO's native bridge registers its decoder and constructs result objects.
-keep class org.futo.ml.inference.SwipeDecoder { native <methods>; }
-keep class org.futo.ml.inference.SwipeDecoder$* { *; }
