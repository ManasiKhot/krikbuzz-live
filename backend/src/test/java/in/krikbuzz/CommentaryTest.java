package in.krikbuzz;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class CommentaryTest {
    final JsonMapper json=JsonMapper.builder().build();

    @Test void onlyGptOssCommentaryUsesStrictOutput() {
        var ai=new MatchAI(json,"","openai/gpt-oss-20b","cached");
        var request=json.valueToTree(ai.payload(List.of(),true));
        assertFalse(request.has("max_tokens"));
        assertEquals(1024,request.path("max_completion_tokens").asInt());
        assertEquals("low",request.path("reasoning_effort").asString());
        assertEquals("json_schema",request.at("/response_format/type").asString());
        assertTrue(request.at("/response_format/json_schema/strict").asBoolean());
        var other=new MatchAI(json,"","other","cached");
        for (var normal:List.of(ai.payload(List.of(),false),other.payload(List.of(),true))) {
            assertEquals(120,normal.get("max_tokens"));
            assertFalse(normal.containsKey("reasoning_effort"));
            assertEquals("json_object",json.valueToTree(normal).at("/response_format/type").asString());
        }
    }

    @Test void cachedCallsUseOnlyValidPairsAndKeepFallback() {
        var ai=new MatchAI(json,"","openai/gpt-oss-20b","cached") {
            int requests;
            @Override JsonNode call(String instruction,Object input,boolean commentary) {
                assertTrue(commentary);
                return json.readTree(++requests==1 ? "{\"calls\":[[0,0]]}" : "{\"calls\":[[0,9]]}");
            }
        };
        var start=Cricket.initial(1,1,null);
        var four=Cricket.deliver(start,"4",1);
        var expected="Four! "+four.batter()+" finds the boundary.";
        assertEquals(expected,ai.commentary(four));
        assertEquals(expected,ai.commentary(four));
        assertEquals(1,ai.requests);
        assertNull(ai.commentary(Cricket.deliver(start,"6",1)));
    }
}
