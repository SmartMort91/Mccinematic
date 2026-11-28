package dev.reverie.client.mixin;

import dev.reverie.client.world.WorldController;
import dev.reverie.core.world.WeatherMode;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-side weather appearance. Only the visual rain/thunder strength is replaced; {@code isRaining()} and
 * the real weather state are untouched, so gameplay logic is unaffected. Injection targets mirror a working
 * 26.x client weather changer (Level#getRainLevel(float) / Level#getThunderLevel(float)). Marked
 * {@code require = 0}: if a target is missing the game still starts and the World page warns that the weather
 * hook is inactive.
 */
@Mixin(Level.class)
public abstract class LevelMixin {

    @Inject(method = "getRainLevel(F)F", at = @At("HEAD"), cancellable = true, require = 0)
    private void reverie$rainLevel(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (!((Level) (Object) this).isClientSide()) {
            return;
        }
        WeatherMode mode = WorldController.weather();
        if (mode == WeatherMode.REAL) {
            return;
        }
        WorldController.noteWeatherHookFired();
        cir.setReturnValue(mode == WeatherMode.CLEAR ? 0.0F : 1.0F);
    }

    @Inject(method = "getThunderLevel(F)F", at = @At("HEAD"), cancellable = true, require = 0)
    private void reverie$thunderLevel(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (!((Level) (Object) this).isClientSide()) {
            return;
        }
        WeatherMode mode = WorldController.weather();
        if (mode == WeatherMode.REAL) {
            return;
        }
        WorldController.noteWeatherHookFired();
        cir.setReturnValue(mode == WeatherMode.THUNDER ? 1.0F : 0.0F);
    }
}
