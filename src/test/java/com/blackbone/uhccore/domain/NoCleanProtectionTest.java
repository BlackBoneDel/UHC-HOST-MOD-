package com.blackbone.uhccore.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoCleanProtectionTest {
    @Test void blocksIncomingUntilExpirationAndDoesNotBlockAtTheExactExpiry() {
        NoCleanProtection protection = new NoCleanProtection();
        UUID player = UUID.randomUUID();
        protection.protect(player, 30, 5_000L);

        assertTrue(protection.blocksIncoming(player, 5_000L));
        assertTrue(protection.blocksIncoming(player, 5_000L + 29_999_999_999L));
        assertFalse(protection.blocksIncoming(player, 5_000L + 30_000_000_000L));
        assertFalse(protection.blocksIncoming(player, 5_000L + 30_000_000_001L));
    }

    @Test void firstAttackEndsActiveProtectionButRemainsAnAllowedAttack() {
        NoCleanProtection protection = new NoCleanProtection();
        UUID player = UUID.randomUUID();
        protection.protect(player, 30, 100L);

        assertTrue(protection.endOnAttack(player, 200L));
        assertFalse(protection.blocksIncoming(player, 201L));
        assertFalse(protection.endOnAttack(player, 202L));
    }

    @Test void expiredProtectionCannotBeRevivedByAnAttack() {
        NoCleanProtection protection = new NoCleanProtection();
        UUID player = UUID.randomUUID();
        protection.protect(player, 1, 0L);

        assertFalse(protection.endOnAttack(player, 1_000_000_000L));
        assertFalse(protection.blocksIncoming(player, 1_000_000_001L));
    }

    @Test void rejectsMissingPlayersAndNonpositiveDurations() {
        NoCleanProtection protection = new NoCleanProtection();
        assertThrows(IllegalArgumentException.class, () -> protection.protect(null, 5, 0L));
        assertThrows(IllegalArgumentException.class, () -> protection.protect(UUID.randomUUID(), 0, 0L));
        assertThrows(IllegalArgumentException.class, () -> protection.protect(UUID.randomUUID(), -1, 0L));
    }

    @Test void clearingRemovesAllProtectionWindows() {
        NoCleanProtection protection = new NoCleanProtection();
        UUID player = UUID.randomUUID();
        protection.protect(player, 5, 0L);
        protection.clear();
        assertFalse(protection.blocksIncoming(player, 1L));
    }
}
