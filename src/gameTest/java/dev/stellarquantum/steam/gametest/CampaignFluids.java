package dev.stellarquantum.steam.gametest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Package-private fluid ledger shared by the campaign GameTests; subclasses add their own stock.
 *
 * <p>Only the fluid a transfer actually moved is credited, with its exact amount, and the caller's
 * stack is never mutated. Campaign fluids are tagless, so a tagged/NBT stack is rejected rather than
 * matched loosely. A fluid id is either fully qualified ({@code gtceu:steam}) or a gtceu shorthand
 * ({@code steam}, {@code glue}, {@code seed_oil}). The base class starts with no fluid at all.</p>
 */
class CampaignFluids {

    private final Map<ResourceLocation, Integer> fluidCounts = new LinkedHashMap<>();

    final void putFluid(FluidStack actual) {
        Objects.requireNonNull(actual, "transferred fluid");
        if (actual.isEmpty()) return;
        int amount = actual.getAmount();
        require(amount > 0, "Transferred fluid amount must be positive, got " + actual);
        require(actual.getTag() == null, "Campaign fluids are tagless; refusing tagged fluid " + actual);
        fluidCounts.merge(keyOf(actual.getFluid()), amount, Math::addExact);
    }

    final FluidStack takeFluid(String id, int amount) {
        require(amount > 0, "Fluid withdrawal amount must be positive, got " + amount);
        Fluid target = fluid(id);
        ResourceLocation fluidKey = keyOf(target);
        int held = fluidCounts.getOrDefault(fluidKey, 0);
        require(held >= amount, "Cannot take " + amount + " mB of " + fluidKey
                + " from the campaign: only " + held + " mB was transferred");
        if (held == amount) {
            fluidCounts.remove(fluidKey);
        } else {
            fluidCounts.put(fluidKey, held - amount);
        }
        return new FluidStack(target, amount);
    }

    final int fluidCount(String id) {
        return fluidCounts.getOrDefault(keyOf(fluid(id)), 0);
    }

    private static Fluid fluid(String id) {
        Objects.requireNonNull(id, "fluid id");
        String full = id.indexOf(':') >= 0 ? id : "gtceu:" + id;
        Fluid fluid = BuiltInRegistries.FLUID.get(new ResourceLocation(full));
        require(fluid != null && fluid != Fluids.EMPTY, "Unknown campaign fluid id: " + id);
        return fluid;
    }

    private static ResourceLocation keyOf(Fluid fluid) {
        return BuiltInRegistries.FLUID.getKey(fluid);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
