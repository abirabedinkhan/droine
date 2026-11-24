package android.os;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

public abstract class AsyncTask<P, G, R> {
    public enum Status { PENDING, RUNNING, FINISHED }
    private static ExecutorService pool(int n) { return Executors.newFixedThreadPool(n, r -> { Thread t = new Thread(r, "AsyncTask"); t.setDaemon(true); return t; }); }
    public static final Executor SERIAL_EXECUTOR = pool(1), THREAD_POOL_EXECUTOR = pool(4);
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private volatile Status status = Status.PENDING;
    private FutureTask<R> task;
    protected abstract R doInBackground(P... p);
    protected void onPreExecute() {}
    protected void onPostExecute(R r) {}
    protected void onProgressUpdate(G... g) {}
    protected void onCancelled() {}
    protected void onCancelled(R r) { onCancelled(); }
    public final AsyncTask<P, G, R> execute(P... p) { return executeOnExecutor(SERIAL_EXECUTOR, p); }
    public final AsyncTask<P, G, R> executeOnExecutor(Executor e, P... p) {
        if (status != Status.PENDING) throw new IllegalStateException("Cannot execute task: already " + status);
        status = Status.RUNNING;
        onPreExecute();
        task = new FutureTask<>(() -> {
            R r = doInBackground(p);
            main.post(() -> { if (cancelled) onCancelled(r); else onPostExecute(r); status = Status.FINISHED; });
            return r;
        }) {
            @Override protected void setException(Throwable t) {
                super.setException(t);
                main.post(() -> { throw new RuntimeException("An error occurred while executing doInBackground()", t); });
            }
        };
        e.execute(task);
        return this;
    }
    protected final void publishProgress(G... g) { main.post(() -> onProgressUpdate(g)); }
    public final boolean cancel(boolean interrupt) { cancelled = true; return task != null && task.cancel(interrupt); }
    public final boolean isCancelled() { return cancelled; }
    public final Status getStatus() { return status; }
    public final R get() throws InterruptedException, java.util.concurrent.ExecutionException { return task.get(); }
}
