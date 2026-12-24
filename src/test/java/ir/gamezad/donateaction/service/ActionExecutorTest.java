package ir.gamezad.donateaction.service;

import ir.gamezad.donateaction.config.CommandStep;
import ir.gamezad.donateaction.donofa.DonationEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ActionExecutorTest {

    @Test
    void replacesAllSupportedPlaceholders() {
        DonationEvent event = new DonationEvent("9", 50000, "IRT", "Ali", "GG!", "paid", false);
        String pos = ActionExecutor.formatPos(12, 64, -30);
        assertEquals("12 64 -30", pos);

        String cmd = ActionExecutor.replacePlaceholders(
                "execute in [world] run summon lightning_bolt [pos] # [player] [donor] [amount] [currency] [message]",
                "Gamezad",
                pos,
                "world_nether",
                event
        );
        assertEquals(
                "execute in world_nether run summon lightning_bolt 12 64 -30 # Gamezad Ali 50000 IRT GG!",
                cmd
        );
    }

    @Test
    void commandStepStripsLeadingSlashAndConvertsDelayToTicks() {
        CommandStep step = new CommandStep("/summon lightning_bolt [pos]", 5.0);
        assertEquals("summon lightning_bolt [pos]", step.command());
        assertEquals(100L, step.delayTicks());

        CommandStep clamped = new CommandStep("say hi", -3.0);
        assertEquals(0L, clamped.delayTicks());
    }
}
