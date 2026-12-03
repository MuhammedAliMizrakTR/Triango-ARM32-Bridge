# Triango keeps its shell helpers by name: they are looked up through
# reflection-free Kotlin singletons, but the JSON models are read reflectively
# by kotlinx.serialization only if it is ever added, so keep the model package.
-keep class com.triango.mualiy.larp.arm.core.model.** { *; }
-dontwarn org.jetbrains.annotations.**
