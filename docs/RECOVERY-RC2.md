# RC2 recovery and performance

RC2 keeps config schema 4. Replace the JAR on a stopped staging server, retain config, license and player storage. Java resource pack remains optional.

## Loot incident procedure

Before a transfer, loot-recovery/pending.properties records a transaction UUID, both player UUIDs, source slot and before/after serialized item bytes for affected slots. The file is forced and published by atomic rename. If that fails, no inventory mutation is attempted. After a verified in-memory transfer, the plugin requests both player saveData() operations, then renames the pending record to last-completed.properties (only the latest completed evidence is retained). On any detected failure, looting is latched off. An unresolved pending file blocks looting after restart even if the config enables it. Carry remains independent.

If /cdrko doctor shows PENDING_REVIEW or LOOT_FAULT:
1. Stop the server. Back up both affected player data files, the CdrKnockout data folder and any relevant AxGraves records/logs.
2. Compare the actual saved inventories and logs to the pending evidence, with an NBT-capable tool appropriate for the server version. The evidence uses Paper ItemStack serialized bytes in base64; EMPTY means an empty slot.
3. Staff must reconcile only the affected items, without blindly restoring full inventories or automatically crediting items. Preserve the original incident evidence.
4. Only after reconciliation, archive pending.properties outside the loot-recovery directory and restart. Confirm doctor shows CLEAR before reopening looting. Do not delete an unresolved journal to bypass the lock.

Independent Minecraft player saves are not atomic, saveData() may not surface every underlying I/O failure, and directory fsync is best effort. The journal is an incident detection and investigation aid, not a guarantee of zero duplication/loss during host power failure or interference by another inventory plugin. The additional synchronous writes per loot transfer cost disk I/O; benchmark on the actual host before production. No automatic journal replay.

## KO storage

Malformed YAML, unsupported schema and invalid KO records stop initialization rather than silently treating data as empty. Preserve and repair the original knockouts.yml offline. Identical tracked sessions and clean flush requests avoid unnecessary writes. YAML temp-file contents are forced before replacement; existing atomic-move fallback remains and is not a full host-crash guarantee.

## Performance

Revive, execution and auto self-revive iterate active KO sessions rather than all online players. Candidate searches use nearby players. Carry/search ticker starts on demand and stops after the last interaction; GUI dirty-slot refresh retained. No measured TPS or latency result is claimed.

## RC3 acceptance gate

Repeat RC1 live tests with actual Paper, WorldGuard, GriefPrevention and AxGraves. Inject process kills before debit, after debit, after credit, between player saves and before journal retirement; inspect on-disk inventory and pending status. Test rollback and disk full, malformed KO storage, reload/quit, concurrent interactions, 30/100 player workload, and compare spark MSPT and storage latency. Keep looting disabled in production until the recovery and load gates pass.
