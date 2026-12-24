package ir.gamezad.donateaction.donofa;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DonationParserTest {

    @Test
    void parsesStringEncodedDataFrame() {
        String frame = """
                {
                  "event": "donate.created",
                  "channel": "user.secret",
                  "data": "{\\"id\\":501,\\"type\\":\\"IRT\\",\\"currency\\":\\"IRT\\",\\"amount\\":500000,\\"name\\":\\"Ali\\",\\"message\\":\\"Keep going!\\",\\"status\\":\\"paid\\"}"
                }
                """;

        Optional<DonationEvent> result = DonationParser.parseFrame(frame);
        assertTrue(result.isPresent());
        DonationEvent event = result.get();
        assertEquals("501", event.id());
        assertEquals(500000.0, event.amount());
        assertEquals("500000", event.formattedAmount());
        assertEquals("IRT", event.currency());
        assertEquals("Ali", event.donorName());
        assertEquals("Keep going!", event.message());
        assertTrue(event.isPaid());
    }

    @Test
    void parsesObjectDataFrameWithLeadingDotEvent() {
        String frame = """
                {
                  "event": ".donate.created",
                  "data": {
                    "id": "77",
                    "type": "USD",
                    "amount": 12.5,
                    "name": "",
                    "description": "Nice stream\\nLine 2",
                    "status": "paid"
                  }
                }
                """;

        Optional<DonationEvent> result = DonationParser.parseFrame(frame);
        assertTrue(result.isPresent());
        DonationEvent event = result.get();
        assertEquals("77", event.id());
        assertEquals(12.5, event.amount());
        assertEquals("12.5", event.formattedAmount());
        assertEquals("USD", event.currency());
        assertEquals("Anonymous", event.donorName());
        assertEquals("Nice stream Line 2", event.message());
        assertTrue(event.isPaid());
    }

    @Test
    void ignoresNonDonationAndMalformedFrames() {
        assertTrue(DonationParser.parseFrame("{\"event\":\"goal.updated\",\"data\":{}}").isEmpty());
        assertTrue(DonationParser.parseFrame("{\"event\":\"pusher:ping\",\"data\":{}}").isEmpty());
        assertTrue(DonationParser.parseFrame("not valid json").isEmpty());
        assertTrue(DonationParser.parseFrame("").isEmpty());
        assertTrue(DonationParser.parseFrame(null).isEmpty());
    }
}
