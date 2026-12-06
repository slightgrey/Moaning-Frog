# Release shrinking rules. Firebase and kotlinx-serialization ship their own consumer rules,
# and the app reads Firestore fields by name (no reflection), so nothing extra is needed yet.

# Keep line numbers in crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
