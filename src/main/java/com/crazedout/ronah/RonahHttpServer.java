package com.crazedout.ronah;

/*
 * Ronah REST Server
 * Copyright (c) 2026 Fredrik Roos.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 * mail: info@crazedout.com
 */
import com.crazedout.ronah.api.APIService;
import com.crazedout.ronah.auth.ClientAccess;
import com.crazedout.ronah.service.AdminService;

import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLServerSocketFactory;
import java.io.IOException;
import java.net.*;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.*;

/** Ronah REST Server, version 1.0. */
public final class RonahHttpServer {
    public static final String server = "Ronah";
    public static final String version = "1.0";
    private final String key;
    public static final Logger logger = Logger.getLogger(RonahHttpServer.class.getName());
    private volatile boolean running;
    public static boolean verbose;
    private volatile ServerSocketFactory serverSocketFactory;
    private volatile boolean secure;
    private ServerSocket serverSocket;
    private Thread listenerThread;
    private final Object lifecycleLock = new Object();
    private final Map<Thread, Socket> clients = new ConcurrentHashMap<>();
    private final APIService apiService;
    private final AdminService adminService;

    public static class ClientCounter {
        int max = System.getProperty("ronah.max.clients") != null ?
                Integer.parseInt(System.getProperty("ronah.max.clients")) : 100;
        volatile int current = 0;
        public synchronized boolean add() {
            if (current + 1 >= max) return false;
            current++;
            return true;
        }
        public synchronized void remove() { current--; }
        public int getCount() { return current; }
    }

    public RonahHttpServer() {
        key = UUID.randomUUID().toString();
        verbose = "true".equals(System.getProperty("ronah.verbose"));
        if (verbose) logger.info("Verbose=true");
        apiService = new APIService();
        adminService = new AdminService();
    }

    public AdminService removeAdminService() {
        Repository.removeService(adminService);
        return adminService;
    }

    public APIService removeAPIService() {
        Repository.removeService(apiService);
        return apiService;
    }

    private ServerSocket createServerSocket(int port) throws IOException {
        ServerSocketFactory factory = serverSocketFactory != null
                ? serverSocketFactory : ServerSocketFactory.getDefault();
        ServerSocket socket = factory.createServerSocket();
        try {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
            return socket;
        } catch (IOException | RuntimeException ex) {
            try { socket.close(); } catch (IOException closeEx) { ex.addSuppressed(closeEx); }
            throw ex;
        }
    }

    /** Original blocking API retained for standalone callers. */
    public void start(int port) {
        try {
            Thread thread = bindAndStart(port);
            thread.join();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not start Ronah on port " + port, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ronah start interrupted; call stop()", ex);
        }
    }

    /** Embedded API: returns only after the socket has been successfully bound. */
    public void startAsync(int port) throws IOException {
        bindAndStart(port);
    }

    private Thread bindAndStart(int port) throws IOException {
        synchronized (lifecycleLock) {
            if (serverSocket != null)
                throw new IllegalStateException("Stop Ronah before restarting");
            ClientCounter counter = new ClientCounter();
            ServerSocket listener = createServerSocket(port);
            try {
                serverSocket = listener;
                running = true;
                listenerThread = new Thread(() -> acceptClients(listener, counter),
                        "Ronah-listener-" + listener.getLocalPort());
                // Embedded startup may be invoked by a daemon coordinator.
                listenerThread.setDaemon(false);
                listenerThread.start();
                if (verbose) logger.info("Ronah REST server listening on port:" + port);
                return listenerThread;
            } catch (RuntimeException | Error ex) {
                running = false;
                try { listener.close(); } catch (IOException closeEx) { ex.addSuppressed(closeEx); }
                serverSocket = null;
                listenerThread = null;
                throw ex;
            }
        }
    }

    private void acceptClients(ServerSocket listener, ClientCounter counter) {
        try {
            while (running && !listener.isClosed()) {
                Socket socket = listener.accept();
                boolean handedOff = false;
                try {
                    if (!running || !ClientAccess.allowed(socket)) continue;
                    Thread worker = new Thread(() -> {
                        try {
                            if (!socket.isClosed()) new HttpHandler(socket, counter);
                        } finally {
                            closeClient(socket);
                            clients.remove(Thread.currentThread());
                        }
                    }, "Ronah-client");
                    clients.put(worker, socket);
                    try {
                        worker.start();
                        handedOff = true;
                    } finally {
                        if (!handedOff) clients.remove(worker);
                    }
                } finally {
                    if (!handedOff) closeClient(socket);
                }
            }
        } catch (IOException | RuntimeException ex) {
            if (running) logger.log(Level.SEVERE, "Ronah listener failed", ex);
        } finally {
            running = false;
            try { listener.close(); }
            catch (IOException ex) { logger.log(Level.WARNING, "Ronah listener close failed", ex); }
        }
    }

    private static void closeClient(Socket socket) {
        try { socket.close(); }
        catch (IOException ex) { logger.log(Level.FINE, "Ronah client close failed", ex); }
    }

    /** Stops and joins listener and handler threads. On timeout retain state for retry. */
    public void stop() throws IOException {
        synchronized (lifecycleLock) {
            running = false;
            long timeout = Math.max(1L, Long.getLong("xia.service.shutdown.timeout.ms", 30000L));
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
            if (serverSocket != null) serverSocket.close();
            try {
                if (listenerThread != null) {
                    listenerThread.join(timeout);
                    if (listenerThread.isAlive()) throw new IOException("Ronah listener did not stop");
                }
                for (Socket socket : clients.values()) closeClient(socket);
                for (Thread worker : clients.keySet()) {
                    if (worker == Thread.currentThread())
                        throw new IOException("Stop Ronah from outside its request handler");
                    worker.join(Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
                    if (worker.isAlive()) throw new IOException("Ronah client did not stop");
                }
                if (!clients.isEmpty()) throw new IOException("Ronah still has active clients");
                serverSocket = null;
                listenerThread = null;
                if (verbose) logger.info("Ronah stopped");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("Ronah shutdown interrupted", ex);
            }
        }
    }

    public boolean isRunning() { return running; }
    public String getKey() { return key; }

    public void setServerSocketFactory(ServerSocketFactory factory) {
        synchronized (lifecycleLock) {
            if (serverSocket != null) throw new IllegalStateException("Stop Ronah before configuring TLS");
            this.serverSocketFactory = factory;
            this.secure = factory instanceof SSLServerSocketFactory;
        }
    }
}
