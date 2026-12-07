Compile-only stand-ins for the few BungeeCord API classes PanesAuth uses (BungeeCord.jar no longer exposes
them to javac). They are never packaged: at runtime the plugin links against the real BungeeCord classes,
whose names and method signatures these match.
