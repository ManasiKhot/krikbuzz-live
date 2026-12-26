package in.krikbuzz;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.json.JsonMapper;

/** Explicit opt-in. Sends three synthetic requests to Groq, never a credential to the logs. */
class GroqCheck {
    @Test void verifyProvider() throws Exception {
        var props=new Properties();
        var file=Path.of("local.properties");
        if (Files.exists(file)) try(var reader=Files.newBufferedReader(file)) { props.load(reader); }
        String key=System.getenv().getOrDefault("GROQ_API_KEY",props.getProperty("app.groq-key",""));
        String model=System.getenv().getOrDefault("GROQ_MODEL",props.getProperty("app.groq-model","llama-3.1-8b-instant"));
        var ai=new MatchAI(JsonMapper.builder().build(),key,model,"per_ball");
        assertTrue(ai.enabled(),"Set app.groq-key in local.properties first");
        var b=Cricket.deliver(Cricket.initial(1,1,null),"4",1);
        assertNotNull(ai.commentary(b),"Commentary fallback. Check model ID, key and quota.");
        var reply=ai.ask("Who is the top scorer?",List.of(b));
        assertEquals("groq",reply.source(),"Question fell back to local rules");
        assertTrue(reply.answer().contains("4 runs"));
        assertEquals("groq",ai.moderate("Beautiful strike!"));
        System.out.println("All three Groq checks passed.");
    }
}
