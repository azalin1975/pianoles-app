# These enum names are persisted in preferences, record keys and practice
# history. Preserve the two small enums across upgrades and backup restores.
-keep enum nl.pianoles.nativepreview.PracticeMode { *; }
-keep enum nl.pianoles.nativepreview.PracticePhrase$Part { *; }
