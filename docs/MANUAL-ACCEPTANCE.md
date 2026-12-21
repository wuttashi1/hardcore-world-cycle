# Manual acceptance checklist

Use an expendable Fabric 26.2 server and a vanilla 26.2 client. Keep external copies before evaluating recovery. Record results separately for each test environment.

1. Install only Fabric API plus HWC on the server; connect with a vanilla client and verify no missing-mod prompt, hardcore hearts, World #1 MOTD.
2. Enter Nether and End; confirm each portal stays within the active run and End dragon progression works.
3. Use a totem with lethal damage: no death count. Test ordinary death, /kill, void, lava and PvP. Non-final death continues the current run; final death has no respawn/spectate button requirement.
4. Watch the cinematic. F adds exactly one vote without swapping items; disconnect removes the vote. For 4 players at 60%, three votes skip. OP /hwc skip works.
5. Verify input and damage are blocked, save/flush/backup/verify finish before unload, then all three target dimensions load and the same connected clients reach World #2.
6. Confirm inventory, ender chest, XP, recipes, advancements, statistics and respawn points reset; configured preservation options are honored.
7. Repeat resets, including two simultaneous deaths. Check only one transaction begins and the world number increments once.
8. Verify backup rotation, /hwc backup list, backup-only without consuming a world number, and restore with 30-second confirmation.
9. Restore an earlier run; check blocks/entities in all dimensions, seed, inventory, positions, time/weather, online and offline players. Check Nether respawn anchors and bed locations.
10. Restart normally; counters, active seed/dimensions, metadata and history persist.
11. On an expendable server only, interrupt at every journal phase. Before commit, original run must recover; after commit, target run must load. Missing or corrupt baseline must not be silently accepted.
12. Simulate disk-full/write denial and corrupt a COPY of a backup. Reset must pause without deleting source data. Repair storage, restart or use /hwc recover as appropriate.
13. Join/leave during each phase, including pending login during unload. Observe connection timeouts on slow storage and measure tick pauses during flush/spawn generation.

No production readiness claim is made until these scenarios have been executed successfully on the actual target environment.
