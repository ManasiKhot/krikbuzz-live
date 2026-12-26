package in.krikbuzz;

import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;
import static org.junit.jupiter.api.Assertions.*;
import static in.krikbuzz.SocketProbe.JSON;

/** Explicit opt-in. Run with -Dtest=LiveCheck against your own running service. */
class LiveCheck {
    final String base=System.getProperty("base","http://localhost:8080").replaceAll("/+$","");
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    JsonNode get(String path) throws Exception {
        var res=http.send(HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(15))
            .GET().build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,res.statusCode());
        return JSON.readTree(res.body());
    }
    @Test @Timeout(100) void fanoutThenReconnect() throws Exception {
        assertEquals("ok",get("/api/health").get("status").asString());
        double rtt=Double.MAX_VALUE,offset=0;
        for (int i=0;i<5;i++) {
            long start=System.currentTimeMillis();
            var result=get("/api/matches");
            long end=System.currentTimeMillis();
            if (end-start<rtt) {
                rtt=end-start;
                offset=result.path("serverTime").asLong()-(start+end)/2.0;
            }
        }
        long cursor=get("/api/matches").at("/matches/0/seq").asLong();
        List<SocketProbe> fans=Collections.synchronizedList(new ArrayList<>());
        try {
            try (var pool=Executors.newVirtualThreadPerTaskExecutor()) {
                var jobs=new ArrayList<Future<?>>();
                for(int n=0;n<50;n++) jobs.add(pool.submit(()->fans.add(new SocketProbe(http,base,cursor))));
                for(var future:jobs) future.get();
            }
            assertEquals(50,fans.size());
            long cutoff=get("/api/matches").at("/matches/0/seq").asLong();
            ArrayList<Double> delays=new ArrayList<>();
            Long previous=null;
            for(long seq=cursor+1;seq<=cutoff+12;seq++) {
                Long timestamp=null;
                for(var fan:fans) {
                    var receipt=fan.ball();
                    var b=receipt.json();
                    assertEquals(seq,b.get("seq").asLong(),"Gap or duplicate");
                    long ts=b.path("ts").asLong();
                    if (timestamp!=null) assertEquals(timestamp.longValue(),ts);
                    timestamp=ts;
                    if (seq>cutoff) delays.add(receipt.time()+offset-ts);
                }
                if (seq>cutoff && previous!=null) assertTrue(timestamp-previous<=3000,"Simulator gap over 3 seconds");
                previous=timestamp;
            }
            Collections.sort(delays);
            assertEquals(600,delays.size());
            System.out.printf("50 clients x 12 balls = 600 ordered receipts. Estimated p95 %.1f ms, max %.1f ms. Best RTT %.1f ms.%n",
                delays.get(569),delays.getLast(),rtt);
            assertTrue(delays.getLast()+rtt/2<1000,"High latency or inconclusive clock estimate");
            assertTrue(delays.getFirst()>=-rtt/2-3,"Clock estimate unreliable");
            long after=cutoff+9;
            var expected=get("/api/matches/demo/balls?since="+after).get("balls");
            assertTrue(expected.size()>=3);
            try (var reconnect=new SocketProbe(http,base,after)) {
                for(var row:expected) {
                    var replay=reconnect.ball().json();
                    assertEquals(++after,replay.get("seq").asLong());
                    assertEquals(row.get("score"),replay.get("score"));
                }
                assertEquals(after+1,reconnect.ball().json().get("seq").asLong());
            }
            System.out.println("Ordered replay of "+expected.size()+" missed balls followed by the next ball.");
        } finally { fans.forEach(SocketProbe::close); }
    }
}
