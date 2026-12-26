package in.krikbuzz;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import static org.junit.jupiter.api.Assertions.*;

class RestartTest {
    ConfigurableApplicationContext start(Path dir) {
        return SpringApplication.run(KrikbuzzApplication.class,
            "--spring.config.name=isolatedqa","--server.address=127.0.0.1","--server.port=0",
            "--app.groq-key=", "--app.autoplay=false",
            "--spring.datasource.url=jdbc:h2:file:"+dir.resolve("match")+";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
    }

    @Test void reopenScorebook(@TempDir Path dir) {
        String pass="synthetic-password";
        try(var app=start(dir)) {
            var auth=app.getBean(AuthService.class);
            var match=app.getBean(MatchService.class);
            for(int i=0;i<4;i++) {
                String email="fan"+i+"@example.test";
                auth.signup(email,"Fan "+i,pass);
                var account=auth.account(email);
                assertFalse(account.hash().contains(pass));
                if(i>0) assertNotEquals(auth.account("fan0@example.test").hash(),account.hash());
                if(i<3) match.predict(account.user().id(),1L,1,1,Cricket.BUCKETS.get(i));
                else {
                    app.getBean(ChatService.class).post(account.user(),"Good start");
                    match.tick("WD");
                    var late=assertThrows(Problem.class,()->match.predict(account.user().id(),1L,1,1,"0-5"));
                    assertEquals(409,late.status);
                }
            }
            for(int i=0;i<6;i++) match.tick("0");
        }
        try(var app=start(dir)) {
            var auth=app.getBean(AuthService.class);
            var store=app.getBean(MatchStore.class);
            var match=app.getBean(MatchService.class);
            assertEquals(7,match.cursor());
            assertEquals(7,match.round().size());
            assertEquals("Good start",store.messages().getFirst().get("text"));
            var board=store.board();
            assertEquals(3,board.size());
            int[] awards={10,3,0};
            for(int i=0;i<3;i++) {
                String email="fan"+i+"@example.test";
                auth.login(email,pass);
                long id=auth.account(email).user().id();
                var history=store.history(id);
                assertEquals(1,history.size());
                assertEquals(awards[i],history.getFirst().get("points"));
                assertEquals(id,board.get(i).get("userId"));
                assertEquals((long)awards[i],board.get(i).get("points"));
            }
            assertEquals(8,match.tick("1").seq());
        }
    }
}
