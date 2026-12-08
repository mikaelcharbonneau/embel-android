# kotlinx.serialization keeps its own generated serializers through its bundled rules.
# Supabase and Ktor ship consumer rules as well; add project rules here only when a release
# build shows a class that was removed.
-dontwarn org.slf4j.impl.StaticLoggerBinder
