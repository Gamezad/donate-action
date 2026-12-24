package ir.gamezad.donateaction.service;

import ir.gamezad.donateaction.config.DonationRule;
import ir.gamezad.donateaction.config.MatchMode;
import ir.gamezad.donateaction.donofa.DonationEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure donation filtering, deduplication, and rule matching engine.
 */
public final class DonationProcessor {

    private final Map<String, Boolean> seenIds;
    private int maxSeenIds;

    public DonationProcessor(int maxSeenIds) {
        this.maxSeenIds = Math.max(10, maxSeenIds);
        this.seenIds = new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > DonationProcessor.this.maxSeenIds;
            }
        };
    }

    public synchronized void setMaxSeenIds(int maxSeenIds) {
        this.maxSeenIds = Math.max(10, maxSeenIds);
        while (seenIds.size() > this.maxSeenIds) {
            String firstKey = seenIds.keySet().iterator().next();
            seenIds.remove(firstKey);
        }
    }

    /**
     * Records a donation ID and returns true if it has NOT been seen before.
     * Simulated events and events without an ID are always accepted.
     */
    public synchronized boolean markIfNew(DonationEvent event) {
        if (event.simulated() || event.id().isEmpty()) {
            return true;
        }
        if (seenIds.containsKey(event.id())) {
            return false;
        }
        seenIds.put(event.id(), Boolean.TRUE);
        return true;
    }

    /**
     * Evaluates which rules match the given donation event.
     * Returns an empty list if the donation is not paid or no rules qualify.
     */
    public List<DonationRule> matchRules(DonationEvent event, List<DonationRule> rules, MatchMode matchMode) {
        if (!event.isPaid() || rules == null || rules.isEmpty()) {
            return List.of();
        }

        List<DonationRule> matched = new ArrayList<>();
        for (DonationRule rule : rules) {
            if (!rule.matchesCurrency(event.currency())) {
                continue;
            }
            if (event.amount() >= rule.minAmount()) {
                matched.add(rule);
            }
        }

        if (matched.isEmpty()) {
            return List.of();
        }

        matched.sort(Comparator.comparingDouble(DonationRule::minAmount));

        if (matchMode == MatchMode.HIGHEST) {
            return List.of(matched.get(matched.size() - 1));
        }

        return List.copyOf(matched);
    }
}
