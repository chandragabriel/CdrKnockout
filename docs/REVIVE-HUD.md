# Vertical Revive HUD — 1.0.5

The bitmap contains REVIVE above a green/gray 20-segment progress bar. The same renderer serves the reviver, target and self-reviver. It uses the native actionbar position, not titles or bossbars. The channel rules, costs, duration and silent-chat defaults are unchanged.

## Installation

1. Download the plugin artifact and HUD-Packs artifact from the same successful GitHub Actions run. Stop the server, replace the JAR, retain the data directory and license.
2. Java: distribute CdrKnockout-HUD-Java.zip as a resource pack, or merge its assets/cdrknockout directory into your existing pack. It targets Java 1.21.11 (format 75.0). Do not overwrite your existing pack.mcmeta. Ensure the pack is loaded before enabling the flag.
3. Bedrock (experimental): place CdrKnockout-HUD-Bedrock.mcpack in the Geyser packs folder and ensure clients accept it. It overrides the hud_actionbar_text control; if you already use a Bedrock UI pack, merge this control into your existing ui/hud_screen.json rather than blindly replacing it. Test existing UI. Geyser does not automatically translate the Java font.
4. Set the relevant platform flag below only after pack deployment. If using a Java-only server with no detection hook, set allow-unknown-java: true. Never enable that option on an undetected crossplay proxy. Restart or use /cdrko reload and reconnect clients to receive the resource pack.

```yaml
revive:
  display:
    actionbar:
      enabled: true
      simple: true
      custom-hud:
        java-enabled: true
        bedrock-enabled: false
        allow-unknown-java: false
```

The flags default to false deliberately. CdrKnockout does not manage resource-pack hosting, acceptance or replace a pre-existing pack; clients without a deployed pack must use the one-line fallback. Bedrock is opt-in after a real-client test; absent pack the marker may show as text, and other HUD packs may conflict. For rollback, disable the matching flag and reload. The old configurable templates remain available with simple: false.

## Build and acceptance

Run `python3 tools/build_revive_hud_packs.py target/hud-packs` to generate both small packs with structural verification. CI builds the JAR and both packs. This is not a real-client rendering test.

- Check Java client loaded pack, default GUI scale and alternate GUI scales. Start a normal revive; title is centered above bar, bar grows left to right, no chat. Compare both participants.
- Test self revive, cancel on damage, successful revival, bleedout, relog and reload. No stale progress beyond native actionbar timeout; countdown resumes while knocked.
- Bedrock: test Geyser client with the experimental pack, desktop and touch UI, alternate GUI scale. Verify unrelated actionbars still render normally. If raw marker or misplaced overlay appears, disable bedrock-enabled immediately.
- Existing server HUD/actionbar plugins may compete for the same channel; coordinate their update priority. Exact pixel position can differ by UI scale and client edition.
