package in.krikbuzz;

import java.util.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableWebSocket
class SocketRegistration implements WebSocketConfigurer {
    private final LiveSocket handler;
    SocketRegistration(LiveSocket handler) { this.handler=handler; }
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler,"/ws");
    }
}

@Component
public class LiveSocket extends TextWebSocketHandler {
    private final Room room;
    private final MatchService match;
    private final MatchStore store;
    private final JsonMapper json;
    LiveSocket(Room room, MatchService match, MatchStore store, JsonMapper json) {
        this.room=room;
        this.match=match;
        this.store=store;
        this.json=json;
    }

    @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        var params=UriComponentsBuilder.fromUri(Objects.requireNonNull(session.getUri())).build().getQueryParams();
        String value=params.getFirst("since");
        long since;
        try { since=Long.parseLong(value==null?"0":value); }
        catch (NumberFormatException bad) { session.close(CloseStatus.BAD_DATA); return; }
        if (!"demo".equals(params.getFirst("matchId")) || since<0) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        boolean sync="1".equals(params.getFirst("sync"));
        var fan=new Room.Fan(session);
        long cutoff=match.subscribe(fan);
        Thread.startVirtualThread(()->write(fan,since,cutoff,sync));
    }
    private void write(Room.Fan fan,long since,long cutoff,boolean sync) {
        WebSocketSession socket=fan.session();
        try {
            if (since>cutoff) {
                if (sync) socket.sendMessage(new TextMessage("{\"type\":\"reset\"}"));
                fan.close(CloseStatus.POLICY_VIOLATION);
                return;
            }
            // Any live ball after cutoff waits in the fan's queue until replay finishes.
            while (since<cutoff && socket.isOpen()) {
                var page=store.page(since,cutoff);
                if (page.isEmpty()) throw new IllegalStateException("Missing delivery");
                for (String body:page) socket.sendMessage(new TextMessage(body));
                since=json.readTree(page.getLast()).get("seq").asLong();
            }
            if (sync) socket.sendMessage(new TextMessage(json.writeValueAsString(
                Map.of("type","caught_up","through",cutoff))));
            while (socket.isOpen()) {
                String payload=fan.queue().take();
                if (payload.isEmpty()) break;
                socket.sendMessage(new TextMessage(payload));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fan.close(CloseStatus.GOING_AWAY);
        } catch (Exception e) {
            fan.close(CloseStatus.SERVER_ERROR);
        } finally { room.remove(socket.getId()); }
    }
    @Override public void afterConnectionClosed(WebSocketSession session,CloseStatus status) {
        room.remove(session.getId());
    }
    @Override public void handleTransportError(WebSocketSession session,Throwable error) throws Exception {
        room.remove(session.getId());
        session.close(CloseStatus.SERVER_ERROR);
    }
}
