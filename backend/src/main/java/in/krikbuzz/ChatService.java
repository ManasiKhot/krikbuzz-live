package in.krikbuzz;

import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ChatService {
    private final MatchAI ai;
    private final MatchStore store;
    private final Room room;
    private final JsonMapper json;
    ChatService(MatchAI ai,MatchStore store,Room room,JsonMapper json) {
        this.ai=ai; this.store=store; this.room=room; this.json=json;
    }
    Map<String,Object> post(AuthService.User user,String text) {
        String source=ai.moderate(text); // Network I/O stays outside both write locks.
        synchronized (this) {
            long now=System.currentTimeMillis();
            long id=store.saveMessage(user.id(),text,now);
            Map<String,Object> message=Map.of("type","chat","id",id,"name",user.name(),
                "text",text,"sent",now,"moderatedBy",source);
            room.publish(json.writeValueAsString(message));
            return message;
        }
    }
}
