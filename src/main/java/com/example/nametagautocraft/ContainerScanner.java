package com.example.nametagautocraft;

import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.*;

public class ContainerScanner {

    public static List<BlockPos> scanShulkers(MinecraftClient client, int radius, Set<BlockPos> ignored) {
        List<BlockPos> results = new ArrayList<>();
        if (client.player == null || client.world == null) return results;

        World world = client.world;
        BlockPos center = client.player.getBlockPos();
        int r = Math.min(5, Math.max(1, radius));

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    BlockPos pos = center.add(dx, dy, dz).toImmutable();
                    if (ignored.contains(pos)) continue;

                    BlockState state = world.getBlockState(pos);
                    if (!(state.getBlock() instanceof ShulkerBoxBlock)) continue;

                    Direction facing = state.get(ShulkerBoxBlock.FACING);
                    BlockPos front = pos.offset(facing);
                    if (world.getBlockState(front).isOpaque()) continue;

                    results.add(pos);
                }
            }
        }

        results.sort(Comparator.comparingDouble(p -> client.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(p))));
        return results;
    }

    public static List<BlockPos> scanDoubleChests(MinecraftClient client, int radius, Set<BlockPos> ignored) {
        List<BlockPos> results = new ArrayList<>();
        if (client.player == null || client.world == null) return results;

        World world = client.world;
        BlockPos center = client.player.getBlockPos();
        int r = Math.min(5, Math.max(1, radius));
        Set<BlockPos> visited = new HashSet<>();

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    BlockPos pos = center.add(dx, dy, dz).toImmutable();
                    if (visited.contains(pos) || ignored.contains(pos)) continue;

                    BlockState state = world.getBlockState(pos);
                    if (!(state.getBlock() instanceof ChestBlock)) continue;

                    ChestType type = state.get(ChestBlock.CHEST_TYPE);
                    if (type == ChestType.SINGLE) continue;

                    Direction partnerDir = ChestBlock.getFacing(state);
                    BlockPos partnerPos = pos.offset(partnerDir).toImmutable();
                    visited.add(pos);
                    visited.add(partnerPos);

                    if (!ignored.contains(partnerPos)) {
                        results.add(pos);
                    }
                }
            }
        }

        results.sort(Comparator.comparingDouble(p -> client.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(p))));
        return results;
    }
}
