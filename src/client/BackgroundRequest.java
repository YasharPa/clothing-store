package client;

import common.Request;
import common.Response;

import javax.swing.SwingWorker;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Sends one request to the server without freezing the window.
 * The waiting happens on a background thread (SwingWorker); the answer is handed to the screen on
 * Swing's own thread, where it is safe to change the window. The employee screens use it for every request.
 */
final class BackgroundRequest {

    // Nobody should create a BackgroundRequest object; it only holds a helper method.
    private BackgroundRequest() {
    }

    /**
     * @param connection the open, logged-in connection
     * @param request    what to ask the server
     * @param onAnswer   called on Swing's thread with the server's answer. If the connection broke,
     *                   it gets a failed Response with a message, so the screen has one case to handle.
     */
    static void send(ServerConnection connection, Request request, Consumer<Response> onAnswer) {
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() throws IOException {
                return connection.send(request);
            }

            @Override
            protected void done() {
                try {
                    onAnswer.accept(get());
                } catch (ExecutionException e) {
                    onAnswer.accept(new Response(false, "Lost the connection to the server. Please log in again."));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }
}
