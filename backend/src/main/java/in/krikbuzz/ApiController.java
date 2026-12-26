package in.krikbuzz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@RestController
@RequestMapping("/api")
public class ApiController {
    private static final String M="/matches/{id}";
    private final MatchService match;
    private final MatchStore store;
    private final MatchAI ai;
    private final AuthService auth;
    private final ChatService chat;
    private final JsonMapper json;
    private final Map<String,Deque<Long>> attempts=new HashMap<>();
    ApiController(MatchService match,MatchStore store,MatchAI ai,AuthService auth,ChatService chat,JsonMapper json) {
        this.match=match; this.store=store; this.ai=ai;
        this.auth=auth; this.chat=chat; this.json=json;
    }
    @JsonIgnoreProperties(ignoreUnknown=true)
    record Credentials(String email,String name,String password) {}
    record Pick(Long roundId,int innings,int over,String bucket) {}
    record Message(String text) {}
    record Question(String question) {}

    private void check(String id) {
        if (!"demo".equals(id)) throw new Problem(404,"Unknown match.");
    }
    private synchronized void limit(String key,int max,long window) {
        long now=System.currentTimeMillis();
        if (attempts.size()>2048) attempts.values().removeIf(q->q.isEmpty() || q.getLast()<now-60000);
        Deque<Long> q=attempts.computeIfAbsent(key,k->new ArrayDeque<>());
        while (!q.isEmpty() && q.getFirst()<=now-window) q.removeFirst();
        if (q.size()>=max) throw new Problem(429,"Please slow down and retry shortly.");
        q.addLast(now);
    }
    @GetMapping("/health") public Object health() { return Map.of("status","ok"); }
    @PostMapping("/auth/signup") public Object signup(@RequestBody Credentials input,HttpServletRequest req) {
        limit("auth:"+req.getRemoteAddr(),30,60_000);
        return auth.signup(input.email,input.name,input.password);
    }
    @PostMapping("/auth/login") public Object login(@RequestBody Credentials input,HttpServletRequest req) {
        limit("auth:"+req.getRemoteAddr(),30,60_000);
        return auth.login(input.email,input.password);
    }
    @PostMapping("/auth/logout") public Object logout(@RequestHeader(value="Authorization",required=false) String header) {
        auth.logout(header);
        return Map.of("ok",true);
    }
    @GetMapping("/matches") public Object matches() {
        return Map.of("matches",List.of(match.snapshot()),"serverTime",System.currentTimeMillis());
    }
    @GetMapping(value=M+"/balls",produces="application/json")
    public void balls(@PathVariable String id,@RequestParam(defaultValue="0") long since,
                      HttpServletResponse response) throws IOException {
        check(id);
        if (since<0) throw new Problem(422,"Invalid sequence.");
        long cutoff=match.cursor();
        response.setContentType("application/json");
        var out=new BufferedWriter(new OutputStreamWriter(response.getOutputStream(),StandardCharsets.UTF_8));
        out.write("{\"balls\":[");
        boolean first=true;
        while (since<cutoff) {
            var page=store.page(since,cutoff);
            if (page.isEmpty()) throw new IOException("Missing delivery");
            for (String b:page) {
                if (!first) out.write(',');
                first=false;
                out.write(b);
            }
            since=json.readTree(page.getLast()).get("seq").asLong();
        }
        out.write("]}");
        out.flush();
    }
    @PostMapping(M+"/predictions")
    public Object predict(@PathVariable String id,@RequestBody Pick p,
                          @RequestHeader(value="Authorization",required=false) String header) {
        check(id);
        return match.predict(auth.require(header).id(),p.roundId,p.innings,p.over,p.bucket);
    }
    @GetMapping(M+"/predictions")
    public Object picks(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String header) {
        check(id);
        return Map.of("predictions",store.history(auth.require(header).id()));
    }
    @GetMapping(M+"/leaderboard") public Object leaderboard(@PathVariable String id) {
        check(id);
        return Map.of("leaderboard",store.board());
    }
    @GetMapping(M+"/chat") public Object chatLog(@PathVariable String id) {
        check(id);
        return Map.of("messages",store.messages());
    }
    @PostMapping(M+"/chat")
    public Object post(@PathVariable String id,@RequestBody Message body,
                       @RequestHeader(value="Authorization",required=false) String header) {
        check(id);
        var user=auth.require(header);
        limit("chat:"+user.id(),10,10000);
        return chat.post(user,Problem.text(body.text,240));
    }
    @PostMapping(M+"/ask")
    public Object ask(@PathVariable String id,@RequestBody Question q,
                      @RequestHeader(value="Authorization",required=false) String header) {
        check(id);
        var user=auth.require(header);
        limit("ask:"+user.id(),12,60_000);
        return ai.ask(Problem.text(q.question,250),match.round());
    }
    @PostMapping(M+"/simulate")
    public Object simulate(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String header) {
        check(id);
        if (!auth.require(header).role().equals("admin")) throw new Problem(403,"Admin only.");
        return match.tick(Cricket.randomOutcome());
    }
}
