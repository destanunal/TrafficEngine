package com.destan.trafficengine.item;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import com.google.common.collect.Multimap;
import com.google.common.collect.ImmutableMultimap;

import com.destan.trafficengine.network.PacketStatus;
import com.destan.trafficengine.data.WorldLocation;
import com.destan.trafficengine.util.ModUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import com.destan.trafficengine.TrafficEngine;
import com.destan.trafficengine.block.AsphaltBlock;
import com.destan.trafficengine.block.AsphaltSlope;
import com.destan.trafficengine.block.ConnectedRoadBlock;
import com.destan.trafficengine.block.PaintedAsphaltSlope;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.registry.ModBlocks;
import com.destan.trafficengine.block.data.RoadType;
import com.destan.trafficengine.client.ClientWrapper;
import com.destan.trafficengine.config.ModCommonConfig;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import com.destan.trafficengine.item.RoadConstructionPlan.Point;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class RoadConstructionTool extends Item {

    public static final String NBT_LOCATION1 = "Location1";
    public static final String NBT_LOCATION2 = "Location2";
    private static final String POINTS = "RoutePoints";
    public static final String LANES = "Lanes", GRADE = "Grade", ANGULAR = "Angular";
    public static final String AUTOMATIC_MARKINGS = "AutomaticMarkings";
    public static final String NBT_ROAD_WIDTH = "RoadWidth";
    public static final String NBT_REPLACE_BLOCKS = "ReplaceBlocks";
    public static final String NBT_ROAD_TYPE = "RoadType";

    public static final boolean DEFAULT_REPLACE_BLOCKS = true;
    public static final byte DEFAULT_ROAD_WIDTH = 7;
    public static final RoadType DEFAULT_ROAD_TYPE = RoadType.ASPHALT;

    private static final int ERROR_TOO_FAR = 1;
    private static final int ERROR_SLOPE_TOO_STEEP = 2;

    // Bound block updates, paint and undo work even on wide bends or slopes.
    public static final int BUILD_WORK_PER_TICK = 32;
    public static final float[] NO_MARKING = new float[0];

    private static byte clientTicks;
    private static final byte FAST_GRAPHICS_CLIENT_TICK_DELAY = 8;
    private static final byte FANCY_GRAPHICS_CLIENT_TICK_DELAY = 4;


    private final float attackDamage;
    private final Multimap<Attribute, AttributeModifier> defaultModifiers;

    public RoadConstructionTool(Tiers tier, Properties properties) {
        super(properties.stacksTo(1).durability(tier.getUses()));

        // DÜZELTME: Aletin saldırı gücünü sıfırladık ve hasar/hız özelliklerini tamamen sildik.
        // Artık altında "+8 Saldırı Hasarı" gibi yeşil silah yazıları çıkmayacak!
        this.attackDamage = 0f;
        this.defaultModifiers = ImmutableMultimap.of();
    }

    // Use the vanilla stone pickaxe's harvesting rules without changing road-building speed.
    private final ItemStack miningTool = new ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE);

    @Override
    public float getDestroySpeed(ItemStack stack, net.minecraft.world.level.block.state.BlockState state) {
        return miningTool.getDestroySpeed(state);
    }

    @Override
    public boolean isCorrectToolForDrops(net.minecraft.world.level.block.state.BlockState state) {
        return miningTool.isCorrectToolForDrops(state);
    }

    public boolean canReplaceBlock(net.minecraft.world.level.block.state.BlockState state) {
        return state.getBlock().defaultDestroyTime() != net.minecraft.world.level.block.Block.INDESTRUCTIBLE
            && (!state.requiresCorrectToolForDrops() || miningTool.isCorrectToolForDrops(state));
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack ingredient) {
        return Tiers.STONE.getRepairIngredient().test(ingredient);
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, net.minecraft.world.level.block.state.BlockState state,
                             BlockPos pos, net.minecraft.world.entity.LivingEntity miner) {
        if (!level.isClientSide && state.getDestroySpeed(level, pos) != 0) {
            stack.hurtAndBreak(1, miner, entity -> entity.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        return true;
    }

    @Override
    public InteractionResult useOn(UseOnContext pContext) {
        Level level = pContext.getLevel();
        BlockPos clickedPos = pContext.getClickedPos();
        Vec3 clickedVec = pContext.getClickLocation();
        Player player = pContext.getPlayer();

        if (player == null) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                initStackTag(pContext.getItemInHand());
                CompoundTag tag = settings(pContext.getItemInHand());
                List<WorldLocation> path = points(tag);
                WorldLocation location = new WorldLocation(clickedPos.getX(),
                    pContext.getClickedFace() == net.minecraft.core.Direction.UP ? clickedVec.y : clickedPos.getY() + 1,
                    clickedPos.getZ(), level);
                if (!path.isEmpty() && !path.get(0).dimension.equals(location.dimension)) path.clear();
                if (!path.isEmpty()) {
                    WorldLocation last = path.get(path.size() - 1);
                    if (last.x == location.x && last.z == location.z) return InteractionResult.SUCCESS;
                }
                path.add(location);
                PacketStatus result = validate(path, level, !tag.getBoolean(GRADE));
                if (!result.noIssues()) {
                    player.displayClientMessage(selectionError(result).withStyle(ChatFormatting.RED), true);
                    return InteractionResult.SUCCESS;
                }
                savePoints(pContext.getItemInHand(), tag, path);
                player.displayClientMessage(Component.translatable("gui.trafficengine.road_builder.placed",
                    path.size(), clickedPos.toShortString()).withStyle(ChatFormatting.GREEN), true);
            }
            return InteractionResult.SUCCESS;
        }
        use(level, player, pContext.getHand());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean canBeDepleted() {
        return true;
    }

    public float getAttackDamage() {
        return attackDamage;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot pSlot) {
        return pSlot == EquipmentSlot.MAINHAND ? this.defaultModifiers : super.getDefaultAttributeModifiers(pSlot);
    }

    @Override
    public boolean isFoil(ItemStack pStack) {
        CompoundTag tag = pStack.getTag();
        return (tag != null && (tag.contains(POINTS) || tag.contains(NBT_LOCATION1) || tag.contains(NBT_LOCATION2))) || super.isFoil(pStack);
    }

    public static CompoundTag settings(ItemStack stack) {
        return stack.getOrCreateTag();
    }

    public static List<WorldLocation> points(CompoundTag tag) {
        List<WorldLocation> result = new ArrayList<>();
        if (tag.contains(POINTS)) {
            var list = tag.getList(POINTS, Tag.TAG_COMPOUND);
            if (list.size() <= RoadConstructionPlan.MAX_POINTS) {
                for (int i = 0; i < list.size(); i++) result.add(WorldLocation.loadFromNbt(list.getCompound(i)));
            }
        } else {
            // Two-point selections saved before 2.6.2.
            if (tag.contains(NBT_LOCATION1)) result.add(WorldLocation.loadFromNbt(tag.getCompound(NBT_LOCATION1)));
            if (tag.contains(NBT_LOCATION2)) result.add(WorldLocation.loadFromNbt(tag.getCompound(NBT_LOCATION2)));
        }
        return result;
    }

    private static void savePoints(ItemStack stack, CompoundTag tag, List<WorldLocation> path) {
        tag.remove(NBT_LOCATION1);
        tag.remove(NBT_LOCATION2);
        tag.remove("NextEndpoint");
        if (path.isEmpty()) tag.remove(POINTS);
        else {
            ListTag points = new ListTag();
            for (WorldLocation p : path) points.add(p.toNbt());
            tag.put(POINTS, points);
        }
    }

    public static void removePoint(ItemStack stack, int index) {
        CompoundTag tag = settings(stack);
        var path = points(tag);
        if (index < 0 || index >= path.size()) return;
        path.remove(index);
        savePoints(stack, tag, path);
    }

    public static void clearSelection(ItemStack stack) {
        savePoints(stack, settings(stack), List.of());
    }

    public static void reset(ItemStack stack) {
        CompoundTag tag = settings(stack);
        tag.putBoolean(NBT_REPLACE_BLOCKS, DEFAULT_REPLACE_BLOCKS);
        tag.putByte(NBT_ROAD_WIDTH, DEFAULT_ROAD_WIDTH);
        tag.putInt(NBT_ROAD_TYPE, DEFAULT_ROAD_TYPE.getIndex());
        tag.remove(LANES);
        tag.remove(GRADE);
        tag.remove(ANGULAR);
        tag.remove(AUTOMATIC_MARKINGS);
        savePoints(stack, tag, List.of());
    }

    public static PacketStatus validate(List<WorldLocation> path, Level level, boolean flat) {
        if (path.size() > RoadConstructionPlan.MAX_POINTS) return PacketStatus.EMPTY;
        double length = 0;
        for (int i = 0; i < path.size(); i++) {
            WorldLocation p = path.get(i);
            if (!level.dimension().location().equals(p.dimension) || !Double.isFinite(p.x + p.y + p.z)
                    || Math.abs(p.x) >= 30000000 || Math.abs(p.z) >= 30000000
                    || level.isOutsideBuildHeight((int)Math.ceil(p.y) - 1)) return PacketStatus.EMPTY;
            if (i == 0) continue;
            WorldLocation previous = path.get(i - 1);
            length += Math.hypot(p.x - previous.x, p.z - previous.z);
            if (length > ModCommonConfig.ROAD_BUILDER_MAX_ROUTE.get()) return PacketStatus.EMPTY;
            PacketStatus status = isLineValid(previous.getLocationVec3(), new Vec3(p.x, flat ? previous.y : p.y, p.z));
            if (!status.noIssues()) return status;
        }
        return PacketStatus.OK;
    }

    public static List<Point> trace(List<WorldLocation> path, boolean smooth, boolean flat) {
        List<Point> points = new ArrayList<>(path.size());
        for (WorldLocation p : path) points.add(new Point(p.x, p.y, p.z));
        return RoadConstructionPlan.trace(points, smooth, flat);
    }

    public static void initStackTag(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (!tag.contains(NBT_ROAD_WIDTH)) tag.putByte(NBT_ROAD_WIDTH, DEFAULT_ROAD_WIDTH);
        if (!tag.contains(NBT_ROAD_TYPE)) tag.putInt(NBT_ROAD_TYPE, DEFAULT_ROAD_TYPE.getIndex());
        if (!tag.contains(NBT_REPLACE_BLOCKS)) tag.putBoolean(NBT_REPLACE_BLOCKS, DEFAULT_REPLACE_BLOCKS);
    }

    public static PacketStatus isLineValid(Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, rise = Math.abs(b.y - a.y);
        double horizontalSquared = dx * dx + dz * dz;
        double distanceSquared = horizontalSquared + rise * rise;
        int maxDistance = ModCommonConfig.ROAD_BUILDER_MAX_ROUTE.get();
        boolean flag1 = Double.isFinite(distanceSquared) && distanceSquared > 1.0E-14
            && horizontalSquared <= maxDistance * maxDistance;
        boolean flag2 = horizontalSquared > 1.0E-14
            && Math.sqrt(horizontalSquared) / rise >= ModCommonConfig.ROAD_BUILDER_MAX_SLOPE.get();
        int status = 0;

        if (!flag1) {
            status = ERROR_TOO_FAR;
        } else if (!flag2) {
            status = ERROR_SLOPE_TOO_STEEP;
        }

        return new PacketStatus(flag1 && flag2 ? PacketStatus.FLAG_OK : PacketStatus.FLAG_ERROR, status, "");
    }

    public static MutableComponent selectionError(PacketStatus validity) {
        if (validity == PacketStatus.EMPTY) return Component.translatable("gui.trafficengine.road_builder.limit",
            RoadConstructionPlan.MAX_POINTS, ModCommonConfig.ROAD_BUILDER_MAX_ROUTE.get());
        return Component.translatable(validity.code() == ERROR_TOO_FAR
            ? "item.trafficengine.road_construction_tool.status_too_far"
            : "item.trafficengine.road_construction_tool.status_slope_too_steep");
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        initStackTag(stack);
        if (level.isClientSide) ClientWrapper.showRoadConstructionToolScreen(stack);
        return InteractionResultHolder.success(stack);
    }

    public RoadBuilderCountResult countBlocksNeeded(Level level, Plan plan, RoadType type, boolean creative) {
        int blocks = 0, slopes = 0;
        boolean changed = false;
        for (RoadCell cell : plan.blocks()) {
            BlockPos pos = cell.pos();
            int layers = cell.layers();
            BlockState existing = level.getBlockState(pos);
            float[] marking = plan.markings().getOrDefault(pos, NO_MARKING);
            BlockState plain = replacementState(type, layers);
            BlockState marked = withMarking(plain, type, layers, marking);
            if (matchesPlannedRoad(level, pos, existing, marked, marking)
                    || (creative ? existing.getBlock().defaultDestroyTime() == Block.INDESTRUCTIBLE
                                 : !canReplaceBlock(existing))) continue;
            changed = true;
            if (canMarkInPlace(existing, plain, marked, marking)) continue;
            if (layers < 8) slopes += layers;
            else blocks++;
        }
        return new RoadBuilderCountResult(blocks, slopes, changed);
    }

    public static BlockState replacementState(RoadType type, int layers) {
        return layers < 8 ? type.getSlope().defaultBlockState().setValue(AsphaltSlope.LAYERS, layers)
            : type.getBlock().defaultBlockState();
    }

    public static BlockState withMarking(BlockState plain, RoadType type, int layers, float[] marking) {
        if (marking.length == 0) return plain;
        if (layers < 8) {
            return ModBlocks.CONNECTED_SLOPES.get(type).get().defaultBlockState()
                .setValue(PaintedAsphaltSlope.LAYERS, layers);
        }
        return ModBlocks.CONNECTED_ROADS.get(type).get().defaultBlockState().setValue(ConnectedRoadBlock.STROKE, true);
    }

    public static boolean canMarkInPlace(BlockState existing, BlockState plain, BlockState marked, float[] marking) {
        return marking.length != 0 && (existing == plain || sameRoadState(existing, marked));
    }

    private static boolean sameRoadState(BlockState existing, BlockState expected) {
        if (existing == expected) return true;
        // While more blocks are placed, connected asphalt can change its arm flags.
        return existing.getBlock() == expected.getBlock() && expected.getBlock() instanceof ConnectedRoadBlock
            && existing.getValue(ConnectedRoadBlock.STROKE).equals(expected.getValue(ConnectedRoadBlock.STROKE))
            && existing.getValue(ConnectedRoadBlock.STYLE) == expected.getValue(ConnectedRoadBlock.STYLE)
            && existing.getValue(RoadBlock.BASE_PAINTED).equals(expected.getValue(RoadBlock.BASE_PAINTED))
            && existing.getValue(RoadBlock.FACING) == expected.getValue(RoadBlock.FACING);
    }

    public static boolean matchesPlannedRoad(Level level, BlockPos pos, BlockState existing, BlockState expected,
            float[] marking) {
        if (marking.length == 0) return existing == expected;
        return sameRoadState(existing, expected)
            && level.getBlockEntity(pos) instanceof ColoredBlockEntity paint
            && paint.getColor() == PaintColor.NONE && paint.getMarkingColor() == PaintColor.WHITE
            && paint.getCustomRoadPattern().isEmpty()
            && paint.getAutomaticLinePosition() == -1 && Arrays.equals(paint.getStrokeVertices(), marking);
    }

    public static void applyRoadMarking(Level level, BlockPos pos, float[] marking) {
        if (marking.length != 0 && level.getBlockEntity(pos) instanceof ColoredBlockEntity paint)
            paint.setRoadStroke(PaintColor.NONE, PaintColor.WHITE, marking, 2, -1);
    }

    public record RoadCell(BlockPos pos, int layers) {}

    public record Plan(List<RoadCell> blocks, Map<BlockPos, float[]> markings, boolean unloaded) {}

    public static Plan calculateRoad(Level level, List<Point> line, byte roadWidth, boolean replaceBlocks, int paintedLanes) {
        List<RoadCell> result = new ArrayList<>();
        if (line.size() < 2) return new Plan(result, Map.of(), false);
        Point start = line.get(0), end = line.get(line.size() - 1);
        boolean joinsStart = isRoadEnd(level, start), joinsEnd = isRoadEnd(level, end);
        var joinCells = new LinkedHashSet<RoadConstructionPlan.Cell>();
        if (joinsStart) joinCells.addAll(RoadConstructionPlan.endJoin(start, line.get(1), roadWidth,
            cell -> isPaved(level, new BlockPos(cell.x(), cell.y(), cell.z()))));
        if (joinsEnd) joinCells.addAll(RoadConstructionPlan.endJoin(end, line.get(line.size() - 2), roadWidth,
            cell -> isPaved(level, new BlockPos(cell.x(), cell.y(), cell.z()))));
        Map<RoadConstructionMarkings.Column, RoadCell> surfaces = paintedLanes > 0 ? new HashMap<>() : Map.of();
        double joinDepth = RoadConstructionPlan.joinDepth(roadWidth);
        for (var slice : RoadConstructionPlan.calculate(line, roadWidth, cell -> true)) {
            for (var entry : slice.entrySet()) {
                var cell = entry.getKey();
                BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
                // Never load remote chunks or silently cut holes in a long route.
                if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) return new Plan(List.of(), Map.of(), true);
                boolean place = replaceBlocks || level.isEmptyBlock(pos);
                // Keep the existing road surface and its hand-painted markings at the joint.
                if (place && ((joinsStart && nearEnd(start, pos, joinDepth)) || (joinsEnd && nearEnd(end, pos, joinDepth)))
                        && isPaved(level, pos)) place = false;
                joinCells.remove(cell);
                RoadCell placement = place ? new RoadCell(pos, entry.getValue()) : null;
                if (place) result.add(placement);
                if (paintedLanes > 0) {
                    var column = new RoadConstructionMarkings.Column(cell.x(), cell.z());
                    // A slope layer follows its base in this slice. Mark only the planned top.
                    if (place) surfaces.put(column, placement);
                    else surfaces.remove(column);
                }
            }
        }
        for (var cell : joinCells) {
            BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
            if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) return new Plan(List.of(), Map.of(), true);
            if (!replaceBlocks && !level.isEmptyBlock(pos)) continue;
            RoadCell placement = new RoadCell(pos, 8);
            result.add(placement);
            if (paintedLanes > 0) surfaces.putIfAbsent(new RoadConstructionMarkings.Column(cell.x(), cell.z()), placement);
        }
        Map<BlockPos, float[]> markings = surfaces.isEmpty() ? Map.of() : new HashMap<>();
        if (!surfaces.isEmpty()) RoadConstructionMarkings.calculate(line, roadWidth, paintedLanes,
                joinsStart ? joinDepth + .5 : .5, joinsEnd ? joinDepth + .5 : .5,
                markingJoins(level, surfaces, start, line.get(1), roadWidth),
                markingJoins(level, surfaces, end, line.get(line.size() - 2), roadWidth),
                surfaces::containsKey)
            .forEach((column, vertices) -> {
                RoadCell surface = surfaces.get(column);
                float height = surface.layers() / 8F + RoadMarkingMesh.LIFT;
                for (int i = 1; i < vertices.length; i += 3) vertices[i] = height;
                markings.put(surface.pos(), vertices);
            });
        return new Plan(result, markings, false);
    }

    private static List<RoadConstructionMarkings.Join> markingJoins(Level level,
            Map<RoadConstructionMarkings.Column, RoadCell> surfaces, Point end, Point inside, int width) {
        double length = end.distance(inside);
        if (length < 1e-7) return List.of();
        double dx = (end.x() - inside.x()) / length, dz = (end.z() - inside.z()) / length;
        double depth = RoadConstructionPlan.joinDepth(width) + 2;
        double halfWidth = width * .5 + 1.5;
        int extent = (int)Math.ceil(halfWidth + depth);
        var joins = new ArrayList<RoadConstructionMarkings.Join>();
        Direction[] faces = {dx > 0 ? Direction.EAST : Direction.WEST, dz > 0 ? Direction.SOUTH : Direction.NORTH};
        for (int x = (int)end.x() - extent; x <= (int)end.x() + extent; x++) {
            for (int z = (int)end.z() - extent; z <= (int)end.z() + extent; z++) {
                double rx = x - end.x(), rz = z - end.z();
                if (Math.abs(rx * dx + rz * dz) > depth || Math.abs(rx * dz - rz * dx) > halfWidth) continue;
                var cell = surfaces.get(new RoadConstructionMarkings.Column(x, z));
                if (cell == null || Math.abs(cell.pos().getY() + cell.layers() / 8.0 - end.y()) > 1) continue;
                for (Direction side : faces) {
                    if (dx * side.getStepX() + dz * side.getStepZ() < .25) continue;
                    BlockPos next = cell.pos().relative(side);
                    if (surfaces.containsKey(new RoadConstructionMarkings.Column(next.getX(), next.getZ()))) continue;
                    var spans = RoadMarkingMesh.markingSpansAt(level, next, side.getOpposite(), cell.layers() / 8.0);
                    boolean xFace = side.getAxis() == Direction.Axis.X;
                    int step = xFace ? side.getStepX() : side.getStepZ();
                    int plane = (xFace ? x : z) + (step > 0 ? 1 : 0);
                    int across = xFace ? z : x;
                    for (var span : spans)
                        joins.add(new RoadConstructionMarkings.Join(xFace, step, plane, across + span.from(), across + span.to()));
                }
            }
        }
        return joins;
    }

    private static boolean isRoadEnd(Level level, Point point) {
        return Math.abs(point.y() - Math.rint(point.y())) < 1e-7
            && isPaved(level, new BlockPos((int)Math.round(point.x()), (int)Math.rint(point.y()) - 1, (int)Math.round(point.z())));
    }

    private static boolean nearEnd(Point end, BlockPos pos, double depth) {
        double dx = pos.getX() - end.x(), dz = pos.getZ() - end.z();
        return Math.abs(pos.getY() + 1 - end.y()) < 1e-7 && dx * dx + dz * dz <= depth * depth + 1;
    }

    private static boolean isPaved(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState state = level.getBlockState(pos);
        return !state.hasProperty(AsphaltSlope.LAYERS)
            && (state.getBlock() instanceof RoadBlock || state.getBlock() instanceof AsphaltBlock);
    }

    public static RoadBuildingData prepareRoadBuilding(Level level, Player player, InteractionHand hand,
            ItemStack stack, List<Point> line, byte roadWidth, boolean replaceBlocks, RoadType roadType, int paintedLanes) {
        Plan plan = calculateRoad(level, line, roadWidth, replaceBlocks, paintedLanes);
        if (plan.unloaded()) player.displayClientMessage(Component.translatable(
            "item.trafficengine.road_construction_tool.stopped.area_unloaded").withStyle(ChatFormatting.RED), true);
        RoadBuildingData data = new RoadBuildingData(plan, player, hand, stack.getItem(), replaceBlocks, roadType);
        if (!data.blocks.isEmpty()) {
            player.getCooldowns().addCooldown(data.toolItem, data.estimatedBuildTicks());
            if (!level.isClientSide) {
                ModUtils.giveAdvancement((ServerPlayer)player, TrafficEngine.MOD_ID, "road_construction_tool", "req");
            }
        }
        return data;
    }

    private static final DustParticleOptions VALID_CENTER = new DustParticleOptions(new Vector3f(0.2f, 0.9f, 0.2f), 1);
    private static final DustParticleOptions INVALID_CENTER = new DustParticleOptions(new Vector3f(0.9f, 0.2f, 0.2f), 1);
    private static final DustParticleOptions ROAD_EDGE = new DustParticleOptions(new Vector3f(1, 1, 0.6f), 0.5f);

    private static Object cachedSelection;
    private static boolean cachedFlat, cachedSmooth;
    private static List<Point> preview = List.of();

    @Environment(EnvType.CLIENT)
    public static void clientTick() {
        if (++clientTicks <= (Minecraft.useFancyGraphics() ? FANCY_GRAPHICS_CLIENT_TICK_DELAY : FAST_GRAPHICS_CLIENT_TICK_DELAY)) return;
        clientTicks = 0;
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        Level level = client.level;
        if (player == null || level == null || client.screen != null) return;
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) stack = player.getOffhandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) return;
        CompoundTag tag = stack.getTag();
        if (tag == null || (!tag.contains(POINTS) && !tag.contains(NBT_LOCATION1) && !tag.contains(NBT_LOCATION2))) return;
        Object key = tag.contains(POINTS) ? tag.get(POINTS) : tag;
        if (key == null) return;
        if (key != cachedSelection || cachedFlat == tag.getBoolean(GRADE)
                || cachedSmooth == tag.getBoolean(ANGULAR) || cachedWidth != tag.getByte(NBT_ROAD_WIDTH)
                || !level.dimension().location().equals(cachedDimension)) {
            cachedSelection = key;
            CompoundTag data = settings(stack);
            cachedFlat = !data.getBoolean(GRADE);
            cachedSmooth = !data.getBoolean(ANGULAR);
            cachedWidth = Math.max(1, Math.min(31, data.getByte(NBT_ROAD_WIDTH)));
            var path = points(data);
            preview = List.of();
            cachedDimension = level.dimension().location();
            if (validate(path, level, cachedFlat).noIssues() && !path.isEmpty()) {
                WorldLocation first = path.get(0);
                preview = path.size() == 1 ? List.of(new Point(first.x, cachedFlat ? Math.ceil(first.y) : first.y, first.z))
                    : trace(path, cachedSmooth, cachedFlat);
            }
        }
        if (preview.isEmpty() || !level.dimension().location().equals(cachedDimension)) return;
        if (preview.size() == 1) {
            Point p = preview.get(0);
            level.addParticle(VALID_CENTER, p.x() + .5, p.y() + .1, p.z() + .5, 0, 0, 0);
            if (client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                double y = cachedFlat ? p.y() : hit.getLocation().y;
                Vec3 a = new Vec3(p.x(), p.y(), p.z());
                Vec3 b = new Vec3(hit.getBlockPos().getX(), y, hit.getBlockPos().getZ());
                var color = isLineValid(a, b).noIssues() ? VALID_CENTER : INVALID_CENTER;
                for (int i = 1; i <= 8; i++) {
                    Vec3 q = a.lerp(b, i / 8.0);
                    level.addParticle(color, q.x + .5, q.y + .1, q.z + .5, 0, 0, 0);
                }
            }
            return;
        }
        int last = preview.size() - 1;
        int samples = Math.min(last, 48);
        for (int i = 0; i <= samples; i++) {
            int k = i * last / samples;
            Point p = preview.get(k);
            double x = p.x() + .5, y = p.y() + .08, z = p.z() + .5;
            if (player.distanceToSqr(x, y, z) > 48 * 48) continue;
            Point a = preview.get(Math.max(0, k - 1)), b = preview.get(Math.min(last, k + 1));
            double scale = cachedWidth * .5 / Math.max(1e-6, a.distance(b));
            double dx = (b.z() - a.z()) * scale, dz = (a.x() - b.x()) * scale;
            level.addParticle(VALID_CENTER, x, y, z, 0, 0, 0);
            level.addParticle(ROAD_EDGE, x + dx, y, z + dz, 0, 0, 0);
            level.addParticle(ROAD_EDGE, x - dx, y, z - dz, 0, 0, 0);
        }
    }

    private static int cachedWidth;
    private static net.minecraft.resources.ResourceLocation cachedDimension;

    public static class RoadBuilderCountResult {
        public final int blocksCount;
        public final int slopesCount;

        public final boolean changed;

        protected RoadBuilderCountResult(int blocksCount, int slopesCount, boolean changed) {
            this.blocksCount = blocksCount;
            this.slopesCount = slopesCount;
            this.changed = changed;
        }
    }

    public static class RoadBuildingData {
        public final List<RoadCell> blocks;
        public final Map<BlockPos, float[]> markings;
        public final Player player;
        public final InteractionHand hand;
        public final Item toolItem;
        public final boolean replaceBlocks;
        public final RoadType roadType;
        public int nextBlock;

        public RoadBuildingData(Plan plan, Player player, InteractionHand hand, Item toolItem, boolean replaceBlocks, RoadType roadType) {
            this.blocks = plan.blocks();
            this.markings = plan.markings();
            this.player = player;
            this.hand = hand;
            this.toolItem = toolItem;
            this.replaceBlocks = replaceBlocks;
            this.roadType = roadType;
        }

        public int estimatedBuildTicks() {
            int work = blocks.size() + markings.size();
            return (work + BUILD_WORK_PER_TICK - 1) / BUILD_WORK_PER_TICK;
        }
    }
}
