# Isolated Paper runtime smoke — RC3

This harness tests the exact RC3 artifact from successful build #63 (run 49308449868). No plugin code or version changes. Run Actions → Paper runtime smoke (isolated RC3) → Run workflow on main. Read https://www.minecraft.net/eula and explicitly tick acceptance before starting the disposable test server. Optional Paper build ID pins a stable 1.21.11 build; blank selects the latest stable 1.21.11 build. Official Paper Fill v3 metadata and SHA-256 are verified, no fallback to another Minecraft version.

The runner starts an isolated localhost server with Java 21, no production data, no connected clients, and a newly generated legitimate license. It checks clean boot and doctor, additive config migration, invalid-config rejection, restart and license preservation, synthetic pending journal detection, and malformed KO storage rejection. Four separate server starts. Logs and machine-readable case statuses are uploaded even on failure when available. The pending file is deliberately synthetic; no actual loot transaction or crash is performed. No player inventories are touched.

This does NOT qualify player gameplay, visual HUD, third-party protection or AxGraves, transfer interruption, or player-load performance. These remain NOT_RUN; Stable remains HOLD until the production qualification checklist is satisfied. Do not install extra plugins in this runner or reuse a production server folder. For local operation use a new directory and explicitly pass --accept-eula to tools/paper_smoke.py with local Paper and RC3 jars.

Paper download reference: https://docs.papermc.io/misc/downloads-service/
