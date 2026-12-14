package dev.cadera.cdrknockout.gameplay;

/** Pure bounded allocation: no inventory writes or Bukkit dependency. */
final class LootAllocation {
    private LootAllocation() {}
    static int[] allocate(int amount, int[] capacity) {
        int[] result = new int[capacity.length];
        int remaining = Math.max(0, amount);
        for (int i = 0; i < result.length && remaining > 0; i++) {
            result[i] = Math.min(remaining, Math.max(0, capacity[i]));
            remaining -= result[i];
        }
        return result;
    }
}
