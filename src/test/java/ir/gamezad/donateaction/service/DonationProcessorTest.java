package ir.gamezad.donateaction.service;

import ir.gamezad.donateaction.config.CommandStep;
import ir.gamezad.donateaction.config.DonationRule;
import ir.gamezad.donateaction.config.MatchMode;
import ir.gamezad.donateaction.donofa.DonationEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DonationProcessorTest {

    private static List<DonationRule> sampleRules() {
        return List.of(
                new DonationRule("small", 10000, "ANY", List.of(new CommandStep("say small", 0))),
                new DonationRule("medium", 50000, "IRT", List.of(new CommandStep("say medium", 0))),
                new DonationRule("big", 100000, "IRT", List.of(new CommandStep("say big", 0)))
        );
    }

    @Test
    void highestModeSelectsOnlyHighestMatchingRule() {
        DonationProcessor processor = new DonationProcessor(50);
        DonationEvent event = new DonationEvent("1", 60000, "IRT", "Ali", "Hi", "paid", false);

        List<DonationRule> matched = processor.matchRules(event, sampleRules(), MatchMode.HIGHEST);
        assertEquals(1, matched.size());
        assertEquals("medium", matched.get(0).id());
    }

    @Test
    void allModeSelectsAllMatchingRulesInAscendingOrder() {
        DonationProcessor processor = new DonationProcessor(50);
        DonationEvent event = new DonationEvent("2", 100000, "IRT", "Ali", "Exact", "paid", false);

        List<DonationRule> matched = processor.matchRules(event, sampleRules(), MatchMode.ALL);
        assertEquals(3, matched.size());
        assertEquals("small", matched.get(0).id());
        assertEquals("medium", matched.get(1).id());
        assertEquals("big", matched.get(2).id());
    }

    @Test
    void filtersByCurrencyAndPaidStatus() {
        DonationProcessor processor = new DonationProcessor(50);

        DonationEvent usd = new DonationEvent("3", 75000, "USD", "Sara", "Yo", "paid", false);
        List<DonationRule> usdMatched = processor.matchRules(usd, sampleRules(), MatchMode.ALL);
        assertEquals(1, usdMatched.size());
        assertEquals("small", usdMatched.get(0).id());

        DonationEvent pending = new DonationEvent("4", 100000, "IRT", "Sara", "Yo", "pending", false);
        assertTrue(processor.matchRules(pending, sampleRules(), MatchMode.ALL).isEmpty());
    }

    @Test
    void deduplicatesDonationIdsWithBoundedCache() {
        DonationProcessor processor = new DonationProcessor(10);
        DonationEvent event = new DonationEvent("dup-1", 50000, "IRT", "Ali", "", "paid", false);
        assertTrue(processor.markIfNew(event));
        assertFalse(processor.markIfNew(event));

        DonationEvent simulated = new DonationEvent("dup-1", 50000, "IRT", "Ali", "", "paid", true);
        assertTrue(processor.markIfNew(simulated));
    }
}
