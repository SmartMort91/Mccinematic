package dev.reverie.client.gui;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Integer slider. Same shape as the slider verified against the 26.2 jar: {@code AbstractSliderButton} with
 * the protected {@code value} field (0..1) and the {@code updateMessage()} / {@code applyValue()} hooks.
 */
public class StyledSlider extends AbstractSliderButton {

    private final int min;
    private final int max;
    private final int step;
    private final IntFunction<String> label;
    private final IntConsumer onChange;

    public StyledSlider(int x, int y, int width, int height, int min, int max, int step, int initial,
                        IntFunction<String> label, IntConsumer onChange) {
        super(x, y, width, height, Component.empty(), normalize(Math.max(min, Math.min(max, initial)), min, max));
        this.min = min;
        this.max = max;
        this.step = Math.max(1, step);
        this.label = label;
        this.onChange = onChange;
        updateMessage();
    }

    private static double normalize(int v, int min, int max) {
        return max == min ? 0.0 : (v - min) / (double) (max - min);
    }

    private int currentValue() {
        int raw = min + (int) Math.round(this.value * (max - min));
        int stepped = Math.round(raw / (float) step) * step;
        return Math.max(min, Math.min(max, stepped));
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(label.apply(currentValue())));
    }

    @Override
    protected void applyValue() {
        onChange.accept(currentValue());
    }
}
