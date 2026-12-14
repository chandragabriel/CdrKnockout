package dev.cadera.cdrknockout.gameplay;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class LootAllocationTest {
    @Test void fullInventory() { assertArrayEquals(new int[]{0,0}, LootAllocation.allocate(64,new int[]{0,0})); }
    @Test void partialCapacity() { assertArrayEquals(new int[]{3,5,0}, LootAllocation.allocate(64,new int[]{3,5,0})); }
    @Test void exactCapacity() { assertArrayEquals(new int[]{3,5,0}, LootAllocation.allocate(8,new int[]{3,5,20})); }
    @Test void boundedAllocation() {
        Random random = new Random(1701);
        for(int t=0;t<10000;t++){
            int amount=random.nextInt(256);
            int[] cap=random.ints(36,0,65).toArray();
            int[] out=LootAllocation.allocate(amount,cap);
            assertEquals(Math.min(amount,Arrays.stream(cap).sum()),Arrays.stream(out).sum());
            for(int i=0;i<cap.length;i++) assertTrue(out[i]>=0 && out[i]<=cap[i]);
        }
    }
    @Test void negativeInputCannotCreateItems() { assertArrayEquals(new int[]{0,0}, LootAllocation.allocate(-1,new int[]{4,5})); }
}
