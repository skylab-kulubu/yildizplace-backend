package com.weblab.rplace.weblab.rplace.webAPI.webSocket;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.Lifecycle;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;

/**
 * Closes the canvas sockets before the web server shuts down. The server waits for its requests to
 * end, and a canvas on SockJS streaming is a request that ends only when its socket is closed. The
 * broker itself keeps its place in the order (starts before the server and stops after it), so a
 * canvas that connects right at the start finds it running.
 */
@Component
public class CanvasSocketsCloseFirst implements SmartLifecycle {

    private final WebSocketHandler sockets;

    private volatile boolean running;

    public CanvasSocketsCloseFirst(@Qualifier("subProtocolWebSocketHandler") WebSocketHandler sockets) {
        this.sockets = sockets;
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        ((Lifecycle) sockets).stop();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    // The last phase to start is the first to stop.
    @Override
    public int getPhase() {
        return DEFAULT_PHASE;
    }
}
