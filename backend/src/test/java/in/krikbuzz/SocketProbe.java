package in.krikbuzz;

import java.net.*;
import java.net.http.*;
import java.util.concurrent.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SocketProbe implements WebSocket.Listener,AutoCloseable {
    static final JsonMapper JSON=JsonMapper.builder().build();
    record Received(JsonNode json,long time) {}
    final BlockingQueue<Received> frames=new LinkedBlockingQueue<>();
    final StringBuilder partial=new StringBuilder();
    final WebSocket socket;

    SocketProbe(HttpClient http,String origin,long since) {
        this(http,origin,since,false);
    }
    SocketProbe(HttpClient http,String origin,long since,boolean sync) {
        URI url=URI.create(origin.replaceFirst("^http","ws")+"/ws?matchId=demo&since="+since+(sync?"&sync=1":""));
        socket=http.newWebSocketBuilder().buildAsync(url,this).orTimeout(20,TimeUnit.SECONDS).join();
    }
    @Override public CompletionStage<?> onText(WebSocket socket,CharSequence data,boolean last) {
        partial.append(data);
        if (last) {
            long now=System.currentTimeMillis();
            frames.add(new Received(JSON.readTree(partial.toString()),now));
            partial.setLength(0);
        }
        socket.request(1);
        return null;
    }
    Received next() throws InterruptedException {
        var event=frames.poll(8,TimeUnit.SECONDS);
        if (event==null) throw new AssertionError("No frame within eight seconds");
        return event;
    }
    Received ball() throws InterruptedException {
        while (true) {
            var event=next();
            if ("ball".equals(event.json.path("type").asString())) return event;
        }
    }
    @Override public void close() { socket.sendClose(1000,"done"); }
}
