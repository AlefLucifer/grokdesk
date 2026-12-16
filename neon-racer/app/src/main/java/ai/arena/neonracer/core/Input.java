package ai.arena.neonracer.core;

/** Frame input state, written by the UI thread, read by the game loop. */
public final class Input {

    public volatile boolean left;
    public volatile boolean right;
    public volatile boolean gas;
    public volatile boolean brake;
    public volatile boolean nitro;

    public void clear() {
        left = false;
        right = false;
        gas = false;
        brake = false;
        nitro = false;
    }
}
