package io.gridpulse.detection;

/**
 * How sure a phone is that it lost mains power, rather than being unplugged by hand.
 */
public enum Confidence {

    /** Charging stopped and the home Wi-Fi went down with it, so the router lost power too. */
    HIGH(1.0),

    /** Charging stopped while the phone was not on Wi-Fi, so there is no second signal to confirm it. */
    LOW(0.5);

    private final double weight;

    Confidence(double weight) {
        this.weight = weight;
    }

    public double weight() {
        return weight;
    }
}
