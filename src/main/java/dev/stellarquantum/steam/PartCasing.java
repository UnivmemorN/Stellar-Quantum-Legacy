package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.registrate.MultiblockMachineBuilder;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.util.Objects;
import java.util.function.Supplier;

// Render overrides and connected-texture appearance are exposed through separate native entry points.
enum PartCasing {
    THERMAL(GTBlocks.CASING_STEEL_SOLID, "block/casings/solid/machine_casing_solid_steel"),
    STEAM(GTBlocks.CASING_BRONZE_BRICKS, "block/casings/solid/machine_casing_bronze_plated_bricks");

    private final Supplier<Block> block;
    private final ResourceLocation texture;

    PartCasing(Supplier<Block> block, String texturePath) {
        this.block = block;
        this.texture = GTCEu.id(texturePath);
    }

    MultiblockMachineDefinition register(MultiblockMachineBuilder<?, ?> builder) {
        builder.model(Objects.requireNonNull(builder.model())
                .andThen(model -> model.addTextureOverride("all", texture)));
        builder.partAppearance((controller, part, side) -> block.get().defaultBlockState());
        return builder.register();
    }
}
