package in.krikbuzz;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static in.krikbuzz.Cricket.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CricketTest {
    final Score start=initial(1,1,null);

    @Test void wideLocksOverWithoutAdvancingLegalBalls() {
        Ball b=deliver(start,"WD",1);
        assertEquals("0.0",b.score().overs());
        assertEquals(1,b.score().runs());
        assertEquals(0,b.batRuns());
        assertEquals(2,b.next().over());
        assertEquals(0,start.runs());
    }
    @Test void completeOverWithTwoExtras() {
        Score s=start;
        for (String x:List.of("4","WD","1","W","NB","0","0","2")) s=deliver(s,x,1).score();
        assertEquals(9,s.runs());
        assertEquals(1,s.wickets());
        assertEquals("1.0",s.overs());
        assertEquals(9.0,s.runRate());
        assertEquals(2,nextWindow(s).over());
        assertEquals(1,deliver(s,"WD",9).score().overRuns());
    }
    @Test void sevenBallsAreNotOnePointOneDecimalOvers() {
        Score s=start;
        for(int n=1;n<=7;n++) s=deliver(s,"2",n).score();
        assertEquals("1.1",s.overs());
        assertEquals(12,s.runRate());
    }
    @Test void predictionBoundaries() {
        for(int n:new int[]{0,5,6,10,11,36}) {
            List<Integer> expected=n<=5?List.of(10,3,0):n<=10?List.of(3,10,3):List.of(0,3,10);
            assertEquals(expected,BUCKETS.stream().map(b->award(b,n)).toList());
        }
    }
    @Test void allOutChaseAndNewRound() {
        Score s=start;
        for(int i=1;i<=10;i++) s=deliver(s,"W",i).score();
        assertTrue(s.finished());
        var chase=deliver(s,"WD",11);
        assertEquals(1,chase.score().target());
        assertTrue(chase.score().finished());
        assertEquals(new Window(2,1,1),chase.next());
    }
    @Test void oddRunAndEndOfOverSwitchStrikeTwice() {
        Score s=start;
        for(int i=1;i<=5;i++) s=deliver(s,"0",i).score();
        var last=deliver(s,"1",6);
        assertEquals(last.batter(),deliver(last.score(),"0",7).batter());
    }
    @Test void untrustedModelCannotPutNumbersInAnAnswer() {
        var json=JsonMapper.builder().build();
        var ai=new MatchAI(json,"fake","test","per_ball") {
            @Override JsonNode call(String instruction,Object input,boolean commentary) {
                return json.readTree("""
                    {"answer":"A Roy has 999 runs","lookup":"top","calls":[[99,99]],"block":true}
                    """);
            }
        };
        var b=deliver(start,"4",1);
        assertNull(ai.commentary(b));
        assertThrows(Problem.class,()->ai.moderate("a coded insult"));
        var reply=ai.ask("Who is the top scorer?",List.of(b));
        assertTrue(reply.answer().contains("4 runs"));
        assertFalse(reply.answer().contains("999"));
        assertEquals("groq",reply.source());
        assertEquals("refused",ai.ask("Who will win tomorrow?",List.of(b)).source());
    }
    @Test void constrainedCallUsesRealName() {
        var json=JsonMapper.builder().build();
        var ai=new MatchAI(json,"fake","test","cached") {
            @Override JsonNode call(String instruction,Object input,boolean commentary) {
                return json.readTree("{\"calls\":[[0,0]]}");
            }
        };
        assertEquals("Four! A Roy finds the boundary.",ai.commentary(deliver(start,"4",1)));
    }
}
