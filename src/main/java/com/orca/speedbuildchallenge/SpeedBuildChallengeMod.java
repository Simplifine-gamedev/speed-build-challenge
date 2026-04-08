package com.orca.speedbuildchallenge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class SpeedBuildChallengeMod implements ModInitializer {
    public static final String MOD_ID = "speed-build-challenge";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final Map<UUID, ChallengeState> activeChallenges = new HashMap<>();
    private static final int CHALLENGE_DURATION = 60 * 20; // 60 seconds in ticks

    @Override
    public void onInitialize() {
        LOGGER.info("Speed Build Challenge mod initialized!");

        CommandRegistrationCallback.EVENT.register(this::registerCommands);
        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!world.isClient && player instanceof ServerPlayerEntity serverPlayer) {
                onBlockPlace(serverPlayer, hitResult.getBlockPos().offset(hitResult.getSide()));
            }
            return ActionResult.PASS;
        });
    }

    private void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher,
                                  CommandRegistryAccess registryAccess,
                                  CommandManager.RegistrationEnvironment environment) {
        dispatcher.register(CommandManager.literal("speedbuild")
            .executes(this::startChallenge));
    }

    private int startChallenge(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();

        if (player == null) {
            source.sendError(Text.literal("This command can only be used by players!"));
            return 0;
        }

        UUID playerId = player.getUuid();

        if (activeChallenges.containsKey(playerId)) {
            source.sendError(Text.literal("You already have an active challenge! Wait for it to finish."));
            return 0;
        }

        StructureTemplate template = StructureTemplates.getRandomTemplate();
        BlockPos origin = player.getBlockPos().add(3, 0, 3);

        ChallengeState state = new ChallengeState(template, origin, CHALLENGE_DURATION);
        activeChallenges.put(playerId, state);

        placeGhostBlocks(player.getServerWorld(), state);

        player.sendMessage(Text.literal("=== SPEED BUILD CHALLENGE ===").formatted(Formatting.GOLD, Formatting.BOLD));
        player.sendMessage(Text.literal("Build: " + template.name).formatted(Formatting.YELLOW));
        player.sendMessage(Text.literal("Time: 60 seconds").formatted(Formatting.AQUA));
        player.sendMessage(Text.literal("Match the glass outline with real blocks!").formatted(Formatting.GREEN));

        return 1;
    }

    private void placeGhostBlocks(ServerWorld world, ChallengeState state) {
        for (Map.Entry<BlockPos, Block> entry : state.template.blocks.entrySet()) {
            BlockPos worldPos = state.origin.add(entry.getKey());
            world.setBlockState(worldPos, Blocks.GLASS.getDefaultState());
            state.ghostPositions.add(worldPos);
        }
    }

    private void onBlockPlace(ServerPlayerEntity player, BlockPos pos) {
        UUID playerId = player.getUuid();
        ChallengeState state = activeChallenges.get(playerId);

        if (state == null) return;

        BlockPos relativePos = pos.subtract(state.origin);
        Block expectedBlock = state.template.blocks.get(relativePos);

        if (expectedBlock == null) return;

        ServerWorld world = player.getServerWorld();
        BlockState placedState = world.getBlockState(pos);

        if (placedState.isOf(expectedBlock)) {
            state.correctPlacements.add(relativePos);
            spawnParticles(world, pos, true);
            player.sendMessage(Text.literal("Correct!").formatted(Formatting.GREEN), true);
        } else if (!placedState.isOf(Blocks.GLASS) && !placedState.isAir()) {
            state.wrongPlacements.add(relativePos);
            spawnParticles(world, pos, false);
            player.sendMessage(Text.literal("Wrong block!").formatted(Formatting.RED), true);
        }
    }

    private void spawnParticles(ServerWorld world, BlockPos pos, boolean correct) {
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.5;
        double z = pos.getZ() + 0.5;

        if (correct) {
            world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 10, 0.5, 0.5, 0.5, 0.0);
        } else {
            world.spawnParticles(ParticleTypes.FLAME, x, y, z, 10, 0.5, 0.5, 0.5, 0.0);
        }
    }

    private void onServerTick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, ChallengeState>> iterator = activeChallenges.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<UUID, ChallengeState> entry = iterator.next();
            UUID playerId = entry.getKey();
            ChallengeState state = entry.getValue();

            ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
            if (player == null) {
                cleanupChallenge(server, state);
                iterator.remove();
                continue;
            }

            state.ticksRemaining--;

            if (state.ticksRemaining % 20 == 0) {
                int secondsLeft = state.ticksRemaining / 20;
                if (secondsLeft == 30 || secondsLeft == 10 || secondsLeft <= 5) {
                    player.sendMessage(Text.literal(secondsLeft + " seconds remaining!").formatted(Formatting.YELLOW), true);
                }
            }

            if (state.ticksRemaining <= 0) {
                endChallenge(player, state);
                iterator.remove();
            }
        }
    }

    private void endChallenge(ServerPlayerEntity player, ChallengeState state) {
        int totalBlocks = state.template.blocks.size();
        int correctBlocks = state.correctPlacements.size();
        int percentage = (int) ((correctBlocks / (double) totalBlocks) * 100);

        cleanupChallenge(player.getServer(), state);

        player.sendMessage(Text.literal("=== CHALLENGE COMPLETE ===").formatted(Formatting.GOLD, Formatting.BOLD));
        player.sendMessage(Text.literal("Structure: " + state.template.name).formatted(Formatting.YELLOW));
        player.sendMessage(Text.literal("Score: " + correctBlocks + "/" + totalBlocks + " blocks (" + percentage + "%)").formatted(Formatting.AQUA));

        if (percentage == 100) {
            player.sendMessage(Text.literal("PERFECT BUILD!").formatted(Formatting.GREEN, Formatting.BOLD));
        } else if (percentage >= 75) {
            player.sendMessage(Text.literal("Great job!").formatted(Formatting.GREEN));
        } else if (percentage >= 50) {
            player.sendMessage(Text.literal("Good effort!").formatted(Formatting.YELLOW));
        } else {
            player.sendMessage(Text.literal("Keep practicing!").formatted(Formatting.RED));
        }
    }

    private void cleanupChallenge(MinecraftServer server, ChallengeState state) {
        ServerWorld world = server.getOverworld();
        for (BlockPos pos : state.ghostPositions) {
            if (world.getBlockState(pos).isOf(Blocks.GLASS)) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState());
            }
        }
    }

    static class ChallengeState {
        final StructureTemplate template;
        final BlockPos origin;
        int ticksRemaining;
        final Set<BlockPos> correctPlacements = new HashSet<>();
        final Set<BlockPos> wrongPlacements = new HashSet<>();
        final Set<BlockPos> ghostPositions = new HashSet<>();

        ChallengeState(StructureTemplate template, BlockPos origin, int ticks) {
            this.template = template;
            this.origin = origin;
            this.ticksRemaining = ticks;
        }
    }

    static class StructureTemplate {
        final String name;
        final Map<BlockPos, Block> blocks;

        StructureTemplate(String name, Map<BlockPos, Block> blocks) {
            this.name = name;
            this.blocks = blocks;
        }
    }

    static class StructureTemplates {
        private static final List<StructureTemplate> TEMPLATES = new ArrayList<>();
        private static final Random random = new Random();

        static {
            TEMPLATES.add(createSmallHouse());
            TEMPLATES.add(createTower());
            TEMPLATES.add(createBridge());
            TEMPLATES.add(createPyramid());
            TEMPLATES.add(createArch());
        }

        static StructureTemplate getRandomTemplate() {
            return TEMPLATES.get(random.nextInt(TEMPLATES.size()));
        }

        private static StructureTemplate createSmallHouse() {
            Map<BlockPos, Block> blocks = new HashMap<>();
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    blocks.put(new BlockPos(x, 0, z), Blocks.OAK_PLANKS);
                }
            }
            for (int y = 1; y <= 3; y++) {
                blocks.put(new BlockPos(0, y, 0), Blocks.OAK_LOG);
                blocks.put(new BlockPos(4, y, 0), Blocks.OAK_LOG);
                blocks.put(new BlockPos(0, y, 4), Blocks.OAK_LOG);
                blocks.put(new BlockPos(4, y, 4), Blocks.OAK_LOG);
            }
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    blocks.put(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
                }
            }
            return new StructureTemplate("Small House", blocks);
        }

        private static StructureTemplate createTower() {
            Map<BlockPos, Block> blocks = new HashMap<>();
            for (int y = 0; y < 6; y++) {
                blocks.put(new BlockPos(0, y, 0), Blocks.COBBLESTONE);
                blocks.put(new BlockPos(2, y, 0), Blocks.COBBLESTONE);
                blocks.put(new BlockPos(0, y, 2), Blocks.COBBLESTONE);
                blocks.put(new BlockPos(2, y, 2), Blocks.COBBLESTONE);
            }
            for (int x = 0; x <= 2; x++) {
                for (int z = 0; z <= 2; z++) {
                    blocks.put(new BlockPos(x, 6, z), Blocks.STONE_BRICKS);
                }
            }
            return new StructureTemplate("Tower", blocks);
        }

        private static StructureTemplate createBridge() {
            Map<BlockPos, Block> blocks = new HashMap<>();
            for (int x = 0; x < 7; x++) {
                blocks.put(new BlockPos(x, 0, 0), Blocks.OAK_PLANKS);
                blocks.put(new BlockPos(x, 0, 1), Blocks.OAK_PLANKS);
                blocks.put(new BlockPos(x, 0, 2), Blocks.OAK_PLANKS);
            }
            blocks.put(new BlockPos(0, 1, 0), Blocks.OAK_FENCE);
            blocks.put(new BlockPos(0, 1, 2), Blocks.OAK_FENCE);
            blocks.put(new BlockPos(6, 1, 0), Blocks.OAK_FENCE);
            blocks.put(new BlockPos(6, 1, 2), Blocks.OAK_FENCE);
            return new StructureTemplate("Bridge", blocks);
        }

        private static StructureTemplate createPyramid() {
            Map<BlockPos, Block> blocks = new HashMap<>();
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    blocks.put(new BlockPos(x, 0, z), Blocks.SANDSTONE);
                }
            }
            for (int x = 1; x < 4; x++) {
                for (int z = 1; z < 4; z++) {
                    blocks.put(new BlockPos(x, 1, z), Blocks.SANDSTONE);
                }
            }
            blocks.put(new BlockPos(2, 2, 2), Blocks.SANDSTONE);
            return new StructureTemplate("Pyramid", blocks);
        }

        private static StructureTemplate createArch() {
            Map<BlockPos, Block> blocks = new HashMap<>();
            for (int y = 0; y < 4; y++) {
                blocks.put(new BlockPos(0, y, 0), Blocks.STONE_BRICKS);
                blocks.put(new BlockPos(4, y, 0), Blocks.STONE_BRICKS);
            }
            blocks.put(new BlockPos(1, 4, 0), Blocks.STONE_BRICKS);
            blocks.put(new BlockPos(2, 4, 0), Blocks.STONE_BRICKS);
            blocks.put(new BlockPos(3, 4, 0), Blocks.STONE_BRICKS);
            return new StructureTemplate("Arch", blocks);
        }
    }
}
