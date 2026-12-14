# Vertical Revive HUD — Java Edition (1.0.6)

REVIVE appears above a green/gray 20-segment progress bar using the native actionbar position. Normal revive and self revive share this renderer. No gameplay change.

1. Download the plugin and HUD-Packs artifacts from the same successful GitHub Actions run. Stop the server, replace the JAR, retain the data directory and license.
2. Distribute CdrKnockout-HUD-Java.zip to Java clients, or merge its assets/cdrknockout directory into your existing Java pack. Do not replace an existing pack.mcmeta. The standalone pack targets Java 1.21.11.
3. Enable the flag only after the pack is deployed. On a confirmed Java-only server without Geyser/Floodgate detection, set allow-unknown-java: true. Never enable this override on an undetected crossplay proxy.
4. Restart or /cdrko reload, and reconnect clients. The config sync adds missing flags automatically; it never enables a pack automatically.

```yaml
revive:
  display:
    actionbar:
      enabled: true
      simple: true
      custom-hud:
        java-enabled: true
        allow-unknown-java: true # Java-only server; false on crossplay
```

Bedrock does not use the custom renderer or need a new resource pack. Remove the old experimental CdrKnockout-HUD-Bedrock.mcpack from Geyser if you installed it; old bedrock-enabled keys are ignored. Clients without an installed Java pack must use the ordinary actionbar (java-enabled: false). No automatic pack delivery or per-client pack acceptance check is implemented.

CI generates and structurally verifies the Java pack. Real-client testing is still required for GUI scale, both revive participants, self revive, cancel/complete, and conflicts with other HUD plugins. Disable java-enabled to roll back the renderer.
