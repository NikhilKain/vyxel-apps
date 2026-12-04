# Keep the instrumentation runner and reflective JUnit entry points out of test-only R8 optimization.
# The application remains fully optimized and signed as a release.
-dontoptimize
-dontobfuscate
-dontshrink
