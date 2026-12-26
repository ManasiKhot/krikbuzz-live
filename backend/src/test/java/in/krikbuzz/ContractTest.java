package in.krikbuzz;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import static org.junit.jupiter.api.Assertions.*;
import static in.krikbuzz.SocketProbe.JSON;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
    "spring.config.name=isolatedqa","app.autoplay=false","app.groq-key=","app.admin-email=admin@example.test","app.admin-password=only-used-in-tests",
    "spring.datasource.url=jdbc:h2:mem:contract;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa","spring.datasource.password="})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ContractTest {
    @LocalServerPort int port;
    @Autowired MatchService match;
    final HttpClient http=HttpClient.newHttpClient();
    final String m="/api/matches/demo";
    final Map<String,String> fan=Map.of("email","fan@example.test","name","Fan","password","example-long-pass","role","admin");
    String bearer;
    String origin() {return "http://127.0.0.1:"+port;}
    JsonNode send(String path,Object body,String token,int expected) throws Exception {
        var request=HttpRequest.newBuilder(URI.create(origin()+path)).header("Content-Type","application/json");
        if (token!=null) request.header("Authorization","Bearer "+token);
        if (body!=null) request.POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        var result=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(expected,result.statusCode(),path);
        return JSON.readTree(result.body());
    }
    @Test @Order(1) void healthAndRoles() throws Exception {
        assertEquals(JSON.readTree("{\"status\":\"ok\"}"),send("/api/health",null,null,200));
        assertEquals("demo",send("/api/matches",null,null,200).at("/matches/0/id").asString());
        send(m+"/simulate",Map.of(),null,401);
        var account=send("/api/auth/signup",fan,null,200);
        assertEquals("fan",account.at("/user/role").asString());
        bearer=account.get("token").asString();
        send(m+"/simulate",Map.of(),bearer,403);
        send("/api/auth/signup",fan,null,409);
        send("/api/auth/login",Map.of("email",fan.get("email"),"password","wrong-password"),null,401);
        send("/api/auth/login",fan,null,200);
        send("/api/matches/missing/balls",null,null,404);
    }
    @Test @Order(2) void predictRaceLockAndScore() throws Exception {
        String path=m+"/predictions";
        var pick=Map.of("innings",1,"over",1,"bucket","6-10");
        send(path,Map.of("innings",1,"over",1,"bucket","INVALID"),bearer,422);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Integer> post=()->http.send(HttpRequest.newBuilder(URI.create(origin()+path))
                .header("Authorization","Bearer "+bearer).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(pick))).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
            var a=pool.submit(post);
            var b=pool.submit(post);
            assertEquals(Set.of(200,409),Set.of(a.get(),b.get()));
        }
        match.tick("WD");
        send(path,pick,bearer,409);
        try(var ws=new SocketProbe(http,origin(),1,true)) {
            assertEquals("caught_up",ws.next().json().path("type").asString());
            for (String event:List.of("1","4","0","0","0","1")) match.tick(event);
            for (int n=2;n<=7;n++) assertEquals(n,ws.ball().json().get("seq").asInt());
            assertEquals(10,ws.next().json().at("/leaderboard/0/points").asInt());
        }
        assertEquals(7,send(path,null,bearer,200).at("/predictions/0/actual").asInt());
        assertEquals(10,send(m+"/leaderboard",null,null,200).at("/leaderboard/0/points").asInt());
    }
    @Test @Order(3) void groundedStatsAndRefusal() throws Exception {
        var answer=send(m+"/ask",Map.of("question","Who is the top scorer?"),bearer,200);
        assertTrue(answer.get("answer").asString().contains("K Sen with 5 runs"));
        var refused=send(m+"/ask",Map.of("question","Who will win?"),bearer,200);
        assertEquals("refused",refused.get("source").asString());
    }
    @Test @Order(4) void replayBeforeLive() throws Exception {
        try(var ws=new SocketProbe(http,origin(),4)) {
            match.tick("NB");
            for(int n=5;n<=8;n++) assertEquals(n,ws.ball().json().get("seq").asInt());
        }
        assertEquals(4,send(m+"/balls?since=4",null,null,200).get("balls").size());
        assertTrue(send(m+"/balls?since=8",null,null,200).get("balls").isEmpty());
    }
    @Test @Order(5) void chatModerationBroadcastAndThrottle() throws Exception {
        send(m+"/chat",Map.of("text","you idiot"),bearer,422);
        try(var ws=new SocketProbe(http,origin(),match.cursor(),true)) {
            assertEquals("caught_up",ws.next().json().path("type").asString());
            for(int i=0;i<5;i++) {
                var msg=send(m+"/chat",Map.of("text","Great shot "+i),bearer,200);
                assertEquals(msg,ws.next().json());
            }
        }
        send(m+"/chat",Map.of("text","one more"),bearer,429);
        assertEquals(5,send(m+"/chat",null,null,200).get("messages").size());
    }
    @Test @Order(6) void adminAndLogout() throws Exception {
        var login=send("/api/auth/login",Map.of("email","admin@example.test","password","only-used-in-tests"),null,200);
        String token=login.get("token").asString();
        send(m+"/simulate",Map.of(),token,200);
        send("/api/auth/logout",Map.of(),token,200);
        send(m+"/simulate",Map.of(),token,401);
    }
    @Test @Order(7) void multiPageHistorySurvivesManyRounds() throws Exception {
        for(int n=0;n<270;n++) match.tick("1");
        var rows=send(m+"/balls?since=9",null,null,200).get("balls");
        assertEquals(270,rows.size());
        for(int n=0;n<rows.size();n++) assertEquals(n+10,rows.get(n).get("seq").asInt());
        assertTrue(rows.get(269).get("roundId").asInt()>1);
    }
    @Autowired MatchStore store;
    @Autowired AuthService auth;

    @Test @Order(8) void throttleExpiresAtTenSeconds() {
        long id=auth.account(fan.get("email")).user().id();
        long start=System.currentTimeMillis()+10001;
        for(int i=0;i<5;i++) store.saveMessage(id,"Shot "+i,start+i);
        var blocked=assertThrows(Problem.class,()->store.saveMessage(id,"Early",start+9999));
        assertEquals(429,blocked.status);
        store.saveMessage(id,"Allowed",start+10000);
    }

}
