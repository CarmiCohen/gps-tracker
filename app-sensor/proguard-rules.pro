# R8 keep rules of the Sensor's release build (SIMP-NOV9.3-S1). The libraries bring their own rules;
# only what they cannot know is here.

# Readable stack traces in the logs: real file and line numbers, the classes renamed.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Error messages fall back to the exception's class name (errorText), so keep exception names.
-keepnames class * extends java.lang.Throwable
