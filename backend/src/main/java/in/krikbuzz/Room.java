package in.krikbuzz;

import java.io.IOException;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;

/** One bounded outgoing queue per fan. Only the writer in LiveSocket sends frames. */
@Component
class Room {
    record Fan(WebSocketSession session, BlockingQueue<String> queue) {
        Fan(WebSocketSession session) { this(session,new ArrayBlockingQueue<>(256)); }
        void close(CloseStatus status) {
            try { session.close(status); } catch (IOException ignored) {}
        }
    }
    private final ConcurrentMap<String,Fan> fans=new ConcurrentHashMap<>();
    void add(Fan fan) { fans.put(fan.session().getId(),fan); }
    void remove(String id) {
        Fan fan=fans.remove(id);
        if (fan!=null) {
            fan.queue().clear();
            fan.queue().offer(""); // End the waiting writer.
        }
    }
    void publish(String payload) {
        for (Fan fan : fans.values()) {
            if (!fan.queue().offer(payload)) {
                remove(fan.session().getId());
                Thread.startVirtualThread(()->fan.close(CloseStatus.SERVICE_OVERLOAD));
            }
        }
    }
}
