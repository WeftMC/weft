package weft.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.carver.CarverPathsCheck;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The ways of the carvers, gone once and used for many chunks, against the carvers of the game that go for each chunk. */
class CarverPathsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theSameEllipsoids() {
        CarverPathsCheck.sameEllipsoids(false, 400, 11L);
    }

    @Test
    void theSameEllipsoidsWithNumbersThatNobodyWouldUse() {
        CarverPathsCheck.sameEllipsoids(true, 900, 12L);
    }

    @Test
    void foundOnlyForTheSame() {
        CarverPathsCheck.foundOnlyForTheSame();
    }
}
