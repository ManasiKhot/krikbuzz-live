package in.krikbuzz;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Pure cricket rules. All public numbers on a ball come from this state transition. */
public final class Cricket {
    public static final int OVERS = 5;
    public static final List<String> TEAMS = List.of("Mumbai Tides", "Pune Falcons");
    public static final List<String> BUCKETS = List.of("0-5", "6-10", "11+");
    static final String[][] PLAYERS = {
        {"A Roy","K Sen","R Shah","M Jain","D Dev","I Ali","S Desai","J Kale","P Ghosh","N Gill","V Paul"},
        {"T Rao","A Joshi","S Khan","V Singh","P Patil","Z Noor","R Das","M More","H Joshi","B Rana","K Rao"}
    };
    public record Window(long roundId, int innings, int over) {}
    public record Score(long roundId, int innings, String team, int runs, int wickets,
                        int legalBalls, String overs, double runRate, Integer target,
                        int overRuns, List<String> marks, int striker, int partner,
                        boolean finished, String result) {}
    public record Ball(String type, String matchId, long seq, long ts, long roundId,
                       int innings, int over, int ball, String outcome, int runs, int batRuns,
                       String batter, String bowler, boolean legal, boolean wicket, boolean overComplete,
                       Score score, Window next, String commentary, String source) {
        public Ball annotate(String line) {
            return new Ball(type,matchId,seq,ts,roundId,innings,over,ball,outcome,runs,batRuns,
                batter,bowler,legal,wicket,overComplete,score,next,line,"groq");
        }
    }

    public static Score initial(long round, int innings, Integer target) {
        return new Score(round,innings,TEAMS.get(innings-1),0,0,0,"0.0",0,target,
            0,List.of(),0,1,false,"");
    }
    static Score nextInnings(Score s) {
        return s.innings==1 ? initial(s.roundId,2,s.runs+1) : initial(s.roundId+1,1,null);
    }
    static boolean overFinished(Score s) {
        return s.marks.stream().filter(Cricket::isLegal).count()==6;
    }
    private static boolean isLegal(String outcome) {
        return !outcome.equals("WD") && !outcome.equals("NB");
    }
    public static Window nextWindow(Score s) {
        // A wide locks an open over even when legalBalls has not advanced.
        boolean started = !s.marks.isEmpty() && !overFinished(s);
        int over = s.legalBalls/6 + (started ? 2 : 1);
        if (s.finished || over > OVERS) {
            Score next = nextInnings(s);
            return new Window(next.roundId, next.innings, 1);
        }
        return new Window(s.roundId, s.innings, over);
    }
    public static int award(String bucket, int runs) {
        int predicted = BUCKETS.indexOf(bucket);
        if (predicted < 0) throw new IllegalArgumentException("Unknown bucket");
        int actual = runs<=5 ? 0 : runs<=10 ? 1 : 2;
        return switch (Math.abs(actual-predicted)) { case 0 -> 10; case 1 -> 3; default -> 0; };
    }
    static String randomOutcome() {
        int value = ThreadLocalRandom.current().nextInt(100);
        if (value<27) return "0";
        if (value<57) return "1";
        if (value<68) return "2";
        if (value<69) return "3";
        if (value<83) return "4";
        if (value<90) return "6";
        if (value<95) return "W";
        return value<98 ? "WD" : "NB";
    }

    public static Ball deliver(Score previous, String outcome, long seq) {
        Score s = previous.finished ? nextInnings(previous) : previous;
        int over = s.legalBalls/6 + 1, number = s.legalBalls%6 + 1;
        String batter = PLAYERS[s.innings-1][s.striker];
        String bowler = PLAYERS[2-s.innings][11-over];
        boolean legal = isLegal(outcome), wicket = outcome.equals("W");
        int bat = legal && !wicket ? Integer.parseInt(outcome) : 0;
        int added = legal ? bat : 1;
        int runs = s.runs+added, wickets = s.wickets+(wicket ? 1 : 0);
        int balls = s.legalBalls+(legal ? 1 : 0);
        boolean complete = legal && number==6;
        boolean fresh = overFinished(s);
        List<String> marks = new ArrayList<>();
        if (!fresh) marks.addAll(s.marks);
        marks.add(outcome);
        int striker = wicket && wickets<10 ? wickets+1 : s.striker;
        int partner = s.partner;
        if ((bat%2==1) != complete) {
            int tmp = striker;
            striker = partner;
            partner = tmp;
        }
        boolean won = s.target!=null && runs>=s.target;
        boolean finished = won || wickets==10 || balls==OVERS*6;
        String result = "";
        if (finished) {
            if (s.target==null) result = TEAMS.get(1)+" need "+(runs+1)+" to win";
            else if (won) result = TEAMS.get(1)+" win by "+(10-wickets)+" wickets";
            else if (runs==s.target-1) result = "Match tied";
            else result = TEAMS.get(0)+" win by "+(s.target-runs-1)+" runs";
        }
        Score score = new Score(s.roundId,s.innings,s.team,runs,wickets,balls,balls/6+"."+balls%6,
            balls==0 ? 0 : Math.round(600.0*runs/balls)/100.0, s.target,
            (fresh ? 0 : s.overRuns)+added,List.copyOf(marks),striker,partner,finished,result);
        String line = switch (outcome) {
            case "W" -> bowler+" removes "+batter+".";
            case "WD" -> "A wide from "+bowler+". One extra.";
            case "NB" -> "No-ball from "+bowler+". One extra.";
            case "0" -> bowler+" keeps "+batter+" quiet. No run.";
            case "1" -> batter+" picks up a single.";
            case "4" -> batter+" finds the boundary for four!";
            case "6" -> batter+" clears the rope for six!";
            default -> batter+" adds "+bat+" runs.";
        };
        return new Ball("ball","demo",seq,System.currentTimeMillis(),s.roundId,s.innings,over,number,
            outcome,added,bat,batter,bowler,legal,wicket,complete,score,nextWindow(score),line,"rules");
    }
}
