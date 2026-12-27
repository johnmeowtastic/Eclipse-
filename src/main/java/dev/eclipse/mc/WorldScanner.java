package dev.eclipse.mc;

import dev.eclipse.core.nav.NavGrid;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

public final class WorldScanner {
    public static final int RADIUS = 20, DOWN = 6, UP = 8;
    private static final int WIDTH = 2 * RADIUS + 1, HEIGHT = DOWN + UP + 1, TOTAL = WIDTH * WIDTH * HEIGHT;
    private static final int MAX_CELLS = 1_500_000;

    private NavGrid grid = new NavGrid();
    private int cursor = TOTAL, cx, cy, cz;

    public NavGrid grid() { return grid; }

    public void reset() {
        grid = new NavGrid();
        cursor = TOTAL;
    }

    public List<int[]> tick(ClientLevel level, BlockPos center, int budget) {
        if (grid.size() > MAX_CELLS) reset();
        if (cursor >= TOTAL) {
            cursor = 0;
            cx = center.getX();
            cy = center.getY();
            cz = center.getZ();
        }
        List<int[]> changes = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.dimensionType().minY();
        for (int n = 0; n < budget && cursor < TOTAL; n++, cursor++) {
            int i = cursor;
            int dy = i % HEIGHT;
            i /= HEIGHT;
            int dz = i % WIDTH;
            int dx = i / WIDTH;
            int x = cx - RADIUS + dx, y = cy - DOWN + dy, z = cz - RADIUS + dz;
            pos.set(x, y, z);
            if (!level.hasChunkAt(pos)) continue;
            byte cls = classify(level, pos, minY);
            byte before = grid.set(x, y, z, cls);
            if (before != NavGrid.UNKNOWN && before != cls) changes.add(new int[]{x, y, z, cls});
        }
        return changes;
    }

    private static byte classify(ClientLevel level, BlockPos pos, int minY) {
        if (pos.getY() < minY) return NavGrid.HAZARD;
        BlockState st = level.getBlockState(pos);
        if (st.isAir()) return NavGrid.AIR;
        FluidState fs = st.getFluidState();
        if (!fs.isEmpty()) return fs.is(FluidTags.LAVA) ? NavGrid.HAZARD : NavGrid.WATER;
        if (st.is(BlockTags.FIRE) || st.is(Blocks.MAGMA_BLOCK) || st.is(Blocks.CACTUS) || st.is(Blocks.SWEET_BERRY_BUSH)
                || st.is(Blocks.WITHER_ROSE) || st.is(Blocks.POWDER_SNOW) || st.is(Blocks.COBWEB)) {
            return NavGrid.HAZARD;
        }
        VoxelShape shape = st.getCollisionShape(level, pos);
        if (shape.isEmpty()) return NavGrid.AIR;
        return shape.max(Direction.Axis.Y) > 1.0 ? NavGrid.TALL : NavGrid.SOLID;
    }
}
