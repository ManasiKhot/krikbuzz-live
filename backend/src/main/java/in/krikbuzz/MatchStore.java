package in.krikbuzz;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import static in.krikbuzz.Cricket.*;

@Repository
public class MatchStore {
    private final JdbcTemplate db;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    MatchStore(JdbcTemplate db,JsonMapper json,TransactionTemplate tx) {
        this.db=db;
        this.json=json;
        this.tx=tx;
    }
    Ball last() {
        return db.query("SELECT body FROM balls ORDER BY seq DESC LIMIT 1",
            (r,i)->json.readValue(r.getString(1),Ball.class)).stream().findFirst().orElse(null);
    }
    List<Ball> currentRound(long round) {
        return db.query("SELECT body FROM balls WHERE round_id=? ORDER BY seq",
            (r,i)->json.readValue(r.getString(1),Ball.class),round);
    }
    List<String> page(long since,long through) {
        return db.queryForList("SELECT body FROM balls WHERE seq>? AND seq<=? ORDER BY seq LIMIT 128",
            String.class,since,through);
    }
    void save(Ball b, String body) {
        // Returning from the transaction is the commit boundary for fan-out.
        tx.executeWithoutResult(status -> {
            db.update("INSERT INTO balls(seq,round_id,body) VALUES(?,?,?)",b.seq(),b.roundId(),body);
            if (b.overComplete() || b.score().finished()) {
                int runs=b.score().overRuns();
                for (String bucket : BUCKETS) {
                    db.update("""
                        UPDATE picks SET points=?,actual=? WHERE round_id=? AND innings=? AND over_no=?
                        AND bucket=? AND points IS NULL AND cancelled=FALSE
                        """,award(bucket,runs),runs,b.roundId(),b.innings(),b.over(),bucket);
                }
                if (b.score().finished()) db.update("""
                    UPDATE picks SET cancelled=TRUE WHERE round_id=? AND innings=? AND over_no>?
                    """,b.roundId(),b.innings(),b.over());
            }
        });
    }
    void updateCommentary(Ball b) {
        db.update("UPDATE balls SET body=? WHERE seq=?",json.writeValueAsString(b),b.seq());
    }
    void predict(long fan,Window w,String bucket) {
        db.update("INSERT INTO picks(fan_id,round_id,innings,over_no,bucket) VALUES(?,?,?,?,?)",
            fan,w.roundId(),w.innings(),w.over(),bucket);
    }
    List<Map<String,Object>> history(long fan) {
        return db.query("""
            SELECT round_id,innings,over_no,bucket,points,actual,cancelled FROM picks
            WHERE fan_id=? ORDER BY round_id DESC,innings DESC,over_no DESC LIMIT 10
            """,(r,i)->{
                Map<String,Object> m=new LinkedHashMap<>();
                m.put("roundId",r.getLong(1));
                m.put("innings",r.getInt(2));
                m.put("over",r.getInt(3));
                m.put("bucket",r.getString(4));
                m.put("points",r.getObject(5));
                m.put("actual",r.getObject(6));
                m.put("void",r.getBoolean(7));
                return m;
            },fan);
    }
    List<Map<String,Object>> board() {
        return db.query("""
            SELECT f.id,f.display_name,SUM(p.points),COUNT(*) FROM picks p
            JOIN fans f ON p.fan_id=f.id WHERE p.points IS NOT NULL
            GROUP BY f.id,f.display_name ORDER BY SUM(p.points) DESC,COUNT(*),f.id LIMIT 50
            """,(r,i)->Map.<String,Object>of("userId",r.getLong(1),"name",r.getString(2),
                "points",r.getLong(3),"played",r.getLong(4)));
    }
    List<Map<String,Object>> messages() {
        var rows=db.query("""
            SELECT m.id,f.display_name,m.content,m.sent FROM messages m JOIN fans f ON m.fan_id=f.id
            ORDER BY m.id DESC LIMIT 50
            """,(r,i)->Map.<String,Object>of("id",r.getLong(1),"name",r.getString(2),
                "text",r.getString(3),"sent",r.getLong(4)));
        return rows.reversed();
    }
    long saveMessage(long fan,String text,long now) {
        // Called under ChatService's write lock. Rate window survives a restart.
        Long n=db.queryForObject("SELECT COUNT(*) FROM messages WHERE fan_id=? AND sent>?",
            Long.class,fan,now-10000);
        if (n!=null && n>=5) throw new Problem(429,"Five messages per ten seconds. Try again shortly.");
        db.update("INSERT INTO messages(fan_id,content,sent) VALUES(?,?,?)",fan,text,now);
        return Objects.requireNonNull(db.queryForObject("SELECT MAX(id) FROM messages WHERE fan_id=?",Long.class,fan));
    }
}
