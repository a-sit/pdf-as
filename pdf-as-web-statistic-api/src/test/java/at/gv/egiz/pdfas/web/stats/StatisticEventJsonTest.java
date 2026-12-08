package at.gv.egiz.pdfas.web.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;

import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class StatisticEventJsonTest {
    @Test
    void statisticEventRoundTrip() {
        var original = new StatisticEvent();
        original.setTimestamp(123456L);
        original.setOperation(StatisticEvent.Operation.SIGNBULK);
        original.setDevice("mobilebku");
        original.setProfileId("profile");
        original.setFilesize(4096);
        original.setUserAgent("user agent");
        original.setStatus(StatisticEvent.Status.ERROR);
        original.setError(new ErrorData("message", List.of("frame"), "PDFASError", 4711L));
        original.setErrorCode(4711L);
        original.setStart(1000L);
        original.setEnd(2000L);
        original.setSource(StatisticEvent.Source.WEB);
        original.setLogged(true);

        var mapper = JsonMapper.builder().build();
        var json = mapper.writeValueAsString(original);
        var restored = mapper.readValue(json, StatisticEvent.class);
        assertEquals(original, restored);
    }
}
