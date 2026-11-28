package dev.reverie.core.camera;

/** Playback state for one camera path. Advance it with real frame time for frame-rate independent motion. */
public final class PathPlayer {

    private final CameraPath path;
    private final PathSampler sampler;
    private double time;
    private double speed = 1.0;
    private boolean playing;
    private boolean finished;

    public PathPlayer(CameraPath path) {
        this.path = path.copy();
        this.sampler = new PathSampler(this.path);
    }

    public CameraPath path() {
        return path;
    }

    public boolean canPlay() {
        return sampler.size() >= 2 && sampler.duration() > 0.0;
    }

    public void play() {
        if (!canPlay()) {
            return;
        }
        if (finished) {
            time = 0.0;
            finished = false;
        }
        playing = true;
    }

    public void pause() {
        playing = false;
    }

    public void stop() {
        playing = false;
        time = 0.0;
        finished = false;
    }

    public void seek(double seconds) {
        time = Math.max(0.0, Math.min(seconds, sampler.duration()));
        finished = false;
    }

    public void setSpeed(double speed) {
        this.speed = Math.max(0.05, Math.min(speed, 16.0));
    }

    /** Advances by {@code dtSeconds} of real time; clamps at the end and flags completion. */
    public void advance(double dtSeconds) {
        if (!playing || dtSeconds <= 0.0) {
            return;
        }
        time += dtSeconds * speed;
        if (time >= sampler.duration()) {
            time = sampler.duration();
            playing = false;
            finished = true;
        }
    }

    public boolean isPlaying() {
        return playing;
    }

    public boolean isFinished() {
        return finished;
    }

    public double time() {
        return time;
    }

    public double duration() {
        return sampler.duration();
    }

    public double progress() {
        double d = sampler.duration();
        return d <= 0.0 ? 0.0 : time / d;
    }

    public CameraSample sample() {
        return sampler.sample(time);
    }
}
