# Python (Chaquopy) calls these classes by name, so R8 must keep them as they are.
-keep class com.renaldibosco.echomobile.** { *; }
-keepclassmembers class com.renaldibosco.echomobile.** { public *; }
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**
