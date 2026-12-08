package dev.rippanda12.skygarden;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** See-through crop models standing where the plan wants something planted. */
public final class GhostBlocks {
    private static final int ALPHA = 0x70;
    private static final int LIGHT = 0xF000F0;
    private static final Map<String, BlockState> STATES = Map.ofEntries(
            Map.entry("SEEDS", Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7)),
            Map.entry("CARROT", Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, 7)),
            Map.entry("POTATO", Blocks.POTATOES.defaultBlockState().setValue(CropBlock.AGE, 7)),
            Map.entry("NETHER_STALK", Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3)),
            Map.entry("SUGAR_CANE", Blocks.SUGAR_CANE.defaultBlockState()),
            Map.entry("CACTUS", Blocks.CACTUS.defaultBlockState()),
            Map.entry("RED_MUSHROOM", Blocks.RED_MUSHROOM.defaultBlockState()),
            Map.entry("BROWN_MUSHROOM", Blocks.BROWN_MUSHROOM.defaultBlockState()),
            Map.entry("PUMPKIN_SEEDS", Blocks.PUMPKIN.defaultBlockState()),
            Map.entry("MELON_SEEDS", Blocks.MELON.defaultBlockState()),
            Map.entry("INK_SACK-3", Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.AGE, 2)),
            Map.entry("DOUBLE_PLANT", Blocks.SUNFLOWER.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER)),
            Map.entry("WILD_ROSE", Blocks.ROSE_BUSH.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER)),
            Map.entry("MOONFLOWER", Blocks.BLUE_ORCHID.defaultBlockState()),
            Map.entry("DEAD_PLANT", Blocks.DEAD_BUSH.defaultBlockState()),
            Map.entry("FIRE", Blocks.FIRE.defaultBlockState()));

    /** state for vanilla crops; item (the mutation's player head from SkyEMI) otherwise. */
    public record Ghost(BlockPos pos, BlockState state, net.minecraft.world.item.ItemStack item) {}

    private static List<Ghost> ghosts = List.of();

    private GhostBlocks() {}

    /** True when a SkyBlock crop id has a block model to show. */
    public static boolean has(String skyblockId) {
        return skyblockId != null && (STATES.containsKey(skyblockId) || head(skyblockId) != null);
    }

    public static Ghost of(BlockPos pos, String skyblockId) {
        BlockState st = STATES.get(skyblockId);
        return new Ghost(pos, st, st == null ? head(skyblockId) : null);
    }

    /** The mutation's item (a textured head) if SkyEMI knows it; null for the paper fallback. */
    private static net.minecraft.world.item.ItemStack head(String skyblockId) {
        var stack = dev.rippanda12.skygarden.gui.CropIcons.icon(Planner.toSolver(skyblockId));
        return stack.isEmpty() || stack.is(net.minecraft.world.item.Items.PAPER) ? null : stack;
    }

    public static void set(List<Ghost> list) {
        ghosts = list;
    }

    public static void render(LevelRenderContext ctx) {
        List<Ghost> list = ghosts;
        if (list.isEmpty()) return;
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        PoseStack pose = ctx.poseStack();
        RandomSource rnd = RandomSource.create();
        List<BlockStateModelPart> parts = new ArrayList<>();
        var mc = Minecraft.getInstance();
        for (Ghost g : list) {
            if (g.item() != null) {
                var rs = new net.minecraft.client.renderer.item.ItemStackRenderState();
                mc.getItemModelResolver().updateForTopItem(rs, g.item(), net.minecraft.world.item.ItemDisplayContext.FIXED, mc.level, null, 0);
                pose.pushPose();
                // Head centred on the slot, a bit above the soil, slowly turning so it reads as a preview.
                pose.translate(g.pos().getX() + 0.5 - cam.x, g.pos().getY() + 0.3 - cam.y, g.pos().getZ() + 0.5 - cam.z);
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((System.currentTimeMillis() % 7200) / 20f));
                rs.submit(pose, ctx.submitNodeCollector(), LIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
                continue;
            }
            parts.clear();
            rnd.setSeed(42);
            models.get(g.state()).collectParts(rnd, parts);
            if (parts.isEmpty()) continue;
            List<BakedQuad> quads = new ArrayList<>();
            for (BlockStateModelPart p : parts) {
                for (Direction d : Direction.values()) quads.addAll(p.getQuads(d));
                quads.addAll(p.getQuads(null));
            }
            pose.pushPose();
            pose.translate(g.pos().getX() - cam.x, g.pos().getY() - cam.y, g.pos().getZ() - cam.z);
            ctx.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), (pp, vc) -> {
                for (BakedQuad q : quads) {
                    Direction dir = q.direction();
                    for (int i = 0; i < 4; i++) {
                        Vector3fc v = q.position(i);
                        long uv = q.packedUV(i);
                        vc.addVertex(pp, v.x(), v.y(), v.z())
                                .setColor(255, 255, 255, ALPHA)
                                .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
                                .setLight(LIGHT)
                                .setNormal(pp, dir.getStepX(), dir.getStepY(), dir.getStepZ());
                    }
                }
            });
            pose.popPose();
        }
    }
}
