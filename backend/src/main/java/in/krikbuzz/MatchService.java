package in.krikbuzz;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;
import static in.krikbuzz.Cricket.*;

@Service
public class MatchService {
    private final MatchStore store;
    private final Room room;
    private final JsonMapper json;
    private final MatchAI ai;
    private Ball last;
    @Value("${app.autoplay:true}") boolean autoplay;

    public MatchService(MatchStore store, Room room, JsonMapper json, MatchAI ai) {
        this.store=store;
        this.room=room;
        this.json=json;
        this.ai=ai;
        this.last=store.last();
    }
    private Score score() { return last==null ? initial(1,1,null) : last.score(); }
    synchronized long cursor() { return last==null ? 0 : last.seq(); }

    // The same monitor serializes registration, prediction lock checks and new balls.
    synchronized long subscribe(Room.Fan fan) {
        room.add(fan);
        return cursor();
    }
    synchronized List<Ball> round() { return store.currentRound(score().roundId()); }
    synchronized Map<String,Object> snapshot() {
        var list=round();
        return Map.of("id","demo","seq",cursor(),"score",score(),"next",nextWindow(score()),
            "teams",TEAMS,"oversLimit",OVERS,"recent",list.subList(Math.max(0,list.size()-60),list.size()),
            "ai",ai.status(),"commentaryMode",ai.mode());
    }

    @Scheduled(fixedDelayString="${app.ball-interval-ms:1000}")
    public void simulate() {
        if (autoplay) tick(randomOutcome());
    }
    synchronized Ball tick(String outcome) {
        Ball b=deliver(score(),outcome,cursor()+1);
        String message=json.writeValueAsString(b);
        store.save(b,message);
        last=b;
        room.publish(message);
        if (b.overComplete() || b.score().finished()) {
            room.publish(json.writeValueAsString(Map.of("type","leaderboard","leaderboard",store.board())));
        }
        if (ai.enabled()) Thread.startVirtualThread(()->{
            String line=ai.commentary(b);
            if (line!=null) annotate(b.annotate(line));
        });
        return b;
    }
    private synchronized void annotate(Ball b) {
        store.updateCommentary(b);
        if (cursor()==b.seq()) last=b;
        room.publish(json.writeValueAsString(Map.of("type","commentary","ballSeq",b.seq(),
            "text",b.commentary(),"source","groq")));
    }
    synchronized Map<String,Object> predict(long fan,Long round,int innings,int over,String bucket) {
        if (bucket==null || !BUCKETS.contains(bucket) || innings<1 || innings>2 || over<1 || over>OVERS)
            throw new Problem(422,"Invalid innings, over or bucket.");
        var window=nextWindow(score());
        if ((round!=null && round!=window.roundId()) || innings!=window.innings() || over!=window.over())
            throw new Problem(409,"That over is locked or not yet open.");
        store.predict(fan,window,bucket);
        return Map.of("roundId",window.roundId(),"innings",innings,"over",over,"bucket",bucket);
    }
}
