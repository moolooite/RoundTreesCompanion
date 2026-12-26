package com.roundtrees.roundtreescompanion;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Since 26.4 the game rounds model offsets to 1/15 of a block when it builds chunks, which leaves ladders
// too close to logs with very thick bark. Those get the next step, everything else keeps its normal shift.
public final class BarkHelper {
    private static final double STEP = 1 / 15.0;
    // The ladder model hangs 0.8 pixels off the block behind it
    private static final double LADDER_GAP = 0.05;
    private static final double MARGIN = 0.005;

    private static final boolean OFFSETS_ARE_ROUNDED = offsetsAreRounded();

    // The models are replaced when resource packs are reloaded, the measurements go with them
    private static volatile Cache cache;

    private record Cache(BlockStateModelSet models, Map<BlockState, float[]> bark) {
    }

    public static Vec3 clearThickBark(Vec3 shift, BlockState ladder, BlockGetter level, BlockPos pos) {
        if (!OFFSETS_ARE_ROUNDED) return shift;

        Direction facing = ladder.getValue(BlockStateProperties.HORIZONTAL_FACING);
        double bark = getBark(level.getBlockState(pos.relative(facing, -1)))[facing.ordinal()];
        if (LADDER_GAP + STEP > bark + MARGIN) return shift;
        return new Vec3(facing.getStepX() * 2 * STEP, 0, facing.getStepZ() * 2 * STEP);
    }

    // How far the model sticks out of its block on each side
    private static float[] getBark(BlockState log) {
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        Cache current = cache;
        if (current == null || current.models != models) cache = current = new Cache(models, new ConcurrentHashMap<>());
        return current.bark.computeIfAbsent(log, state -> measure(models, state));
    }

    private static float[] measure(BlockStateModelSet models, BlockState log) {
        float[] bark = new float[6];
        try {
            List<BlockStateModelPart> parts = new ArrayList<>();
            models.get(log).collectParts(RandomSource.create(0), parts);
            for (BlockStateModelPart part : parts) {
                measure(part.getQuads(null), bark);
                for (Direction side : Direction.values()) measure(part.getQuads(side), bark);
            }
        } catch (RuntimeException e) {
            // A modded model that can't be read like this counts as a normal log
            return new float[6];
        }
        return bark;
    }

    private static void measure(List<BakedQuad> quads, float[] bark) {
        for (BakedQuad quad : quads) {
            for (int i = 0; i < 4; i++) {
                Vector3fc corner = quad.position(i);
                for (Direction side : Direction.values()) {
                    float along = corner.get(side.getAxis().ordinal());
                    float out = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along - 1 : -along;
                    if (out > bark[side.ordinal()]) bark[side.ordinal()] = out;
                }
            }
        }
    }

    private static boolean offsetsAreRounded() {
        try {
            Class.forName("com.mojang.blaze3d.vertex.SectionBufferBuilder", false, BarkHelper.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
