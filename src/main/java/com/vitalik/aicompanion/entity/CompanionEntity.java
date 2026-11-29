package com.vitalik.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.world.SimpleMenuProvider;
import com.vitalik.aicompanion.menu.ResidentMenu;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;

public class CompanionEntity extends AgeableMob {
    private static final String[] FIRST_NAMES = {
        "Артем", "Данило", "Марко", "Остап", "Лев", "Тарас", "Мирон", "Богдан",
        "Софія", "Марта", "Олена", "Дарина", "Анна", "Мілана", "Злата", "Ірина",
        "Еллі", "Рей", "Нора", "Ліам", "Емма", "Томас", "Лука", "Мія"
    };
    private static final String[] JOBS = {"Безробітний", "Будівельник", "Лісоруб", "Фермер", "Шахтар", "Ремісник"};
    private static final String[] PERSONALITIES = {"Доброзичливий", "Сміливий", "Спокійний", "Допитливий", "Працьовитий", "Сором'язливий"};

    private String residentName = "";
    private String profession = "Безробітний";
    private String personality = "Доброзичливий";
    private int skinVariant;
    private int hunger = 100;
    private int happiness = 70;
    private int socialNeed = 50;
    private int workCooldown;
    private int sleepCooldown;
    private int breedingCooldown;
    private UUID partner;
    private BlockPos homePos;
    private UUID followTarget;
    private BlockPos workTarget;
    private BlockPos workCenter;
    private String assignedCity = "";
    private String resourceOrder = "Деревина";
    private int buildStep;
    private int workProgress;
    private int workRequiredTicks;
    private final SimpleContainer backpack = new SimpleContainer(18);
    private final Map<UUID, Integer> relationships = new HashMap<>();
    private boolean playerCommanded;
    private String currentOrder = "Самостійне життя";

    public CompanionEntity(EntityType<? extends AgeableMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 24.0D)
            .add(Attributes.MOVEMENT_SPEED, 0.28D)
            .add(Attributes.FOLLOW_RANGE, 32.0D)
            .add(Attributes.ATTACK_DAMAGE, 2.0D);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new SocialGoal(this));
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.75D));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    private void randomizeIdentity() {
        residentName = FIRST_NAMES[getRandom().nextInt(FIRST_NAMES.length)];
        profession = JOBS[getRandom().nextInt(JOBS.length)];
        personality = PERSONALITIES[getRandom().nextInt(PERSONALITIES.length)];
        skinVariant = getRandom().nextInt(4);
        setCustomName(Component.literal(residentName));
        setCustomNameVisible(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (residentName.isBlank()) randomizeIdentity();

        if (tickCount % 200 == 0) {
            hunger = Math.max(0, hunger - 1);
            socialNeed = Math.min(100, socialNeed + 2);
            if (hunger < 20) happiness = Math.max(0, happiness - 2);
            else if (hunger > 70) happiness = Math.min(100, happiness + 1);
            if (workCooldown > 0) workCooldown--;
            if (sleepCooldown > 0) sleepCooldown--;
            if (breedingCooldown > 0) breedingCooldown--;
        }

        // Simple offline day/night routine. Residents seek shelter at night and resume life at dawn.
        if (!level().isDay() && !isBaby()) {
            if (getPose() != Pose.SLEEPING) {
                BlockPos bed = findNearbyBed();
                if (bed != null && distanceToSqr(Vec3.atCenterOf(bed)) > 2.5D) {
                    getNavigation().moveTo(bed.getX() + 0.5D, bed.getY(), bed.getZ() + 0.5D, 0.9D);
                } else {
                    getNavigation().stop();
                    setPose(Pose.SLEEPING);
                }
            }
        } else if (getPose() == Pose.SLEEPING) {
            setPose(Pose.STANDING);
            happiness = Math.min(100, happiness + 5);
        }

        if (tickCount % 10 == 0) collectNearbyDrops();
        if (hunger < 75 && tickCount % 400 == 0) eatFromBackpack();
        if (followTarget != null && tickCount % 10 == 0) {
            Player target = level().getPlayerByUUID(followTarget);
            if (target == null || !target.isAlive()) followTarget = null;
            else if (distanceToSqr(target) > 9.0D) getNavigation().moveTo(target, 1.05D);
        }
        if ((currentOrder.startsWith("Добуває:") || currentOrder.equals("Працює на фермі")) && tickCount % 20 == 0) processWorkOrder();
        if (currentOrder.startsWith("Будує") && tickCount % 8 == 0) buildShelterStep();

        // Residents occasionally meet, become friends and may start a family.
        if (tickCount % 100 == 0 && !isBaby()) socialize();
        if (tickCount % 2400 == 0 && !isBaby() && hunger < 100) hunger = Math.min(100, hunger + 4);
        if (tickCount % 400 == 0 && currentOrder.equals("Самостійне життя") && workCooldown == 0) chooseDailyWork();
    }

    private BlockPos findNearbyBed() {
        BlockPos origin = blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-12, -3, -12), origin.offset(12, 3, 12))) {
            if (level().getBlockState(pos).isBed(level(), pos, this)) {
                double d = pos.distToCenterSqr(position());
                if (d < bestDistance) { bestDistance = d; best = pos.immutable(); }
            }
        }
        return best;
    }

    private void chooseDailyWork() {
        if (!level().isDay() || getPose() == Pose.SLEEPING) return;
        if (profession.equals("Безробітний")) {
            String[] options = {"Будівельник", "Лісоруб", "Фермер", "Шахтар"};
            profession = options[getRandom().nextInt(options.length)];
        }
        switch (profession) {
            case "Лісоруб" -> { currentOrder = "Добуває деревину"; workTarget = null; }
            case "Фермер" -> { currentOrder = "Працює на фермі"; workTarget = null; }
            case "Шахтар" -> { currentOrder = "Добуває камінь"; workTarget = null; }
            case "Будівельник" -> { currentOrder = "Будує хатину"; buildStep = 0; }
            default -> {
                Vec3 target = DefaultRandomPos.getPos(this, 12, 5);
                if (target != null) getNavigation().moveTo(target.x, target.y, target.z, 0.8D);
            }
        }
        workCooldown = 20;
    }

    private void socialize() {
        List<CompanionEntity> nearby = level().getEntitiesOfClass(CompanionEntity.class, getBoundingBox().inflate(7),
            other -> other != this && other.isAlive() && !other.isBaby());
        if (nearby.isEmpty()) return;
        CompanionEntity other = nearby.get(getRandom().nextInt(nearby.size()));
        if (distanceToSqr(other) > 4.0D) getNavigation().moveTo(other, 0.75D);
        socialNeed = Math.max(0, socialNeed - 5);
        happiness = Math.min(100, happiness + 1);
        int bond = relationships.merge(other.getUUID(), 1, Integer::sum);
        other.relationships.merge(getUUID(), 1, Integer::sum);
        if (partner == null && other.partner == null && bond >= 8 && !personality.equals("Сором'язливий")
                && !other.personality.equals("Сором'язливий")) {
            partner = other.getUUID();
            other.partner = getUUID();
        }
        if (partner != null && partner.equals(other.getUUID()) && bond >= 15 && breedingCooldown == 0
                && other.breedingCooldown == 0 && getRandom().nextInt(80) == 0) {
            long adults = level().getEntitiesOfClass(CompanionEntity.class, getBoundingBox().inflate(32),
                resident -> resident.isAlive() && !resident.isBaby()).size();
            if (adults < 20) {
                CompanionEntity baby = (CompanionEntity) getBreedOffspring((ServerLevel) level(), other);
                if (baby != null) {
                    baby.setBaby(true);
                    baby.moveTo(getX() + 0.7D, getY(), getZ() + 0.7D, getYRot(), 0);
                    level().addFreshEntity(baby);
                    breedingCooldown = 24000;
                    other.breedingCooldown = 24000;
                    level().broadcastEntityEvent(this, (byte) 18);
                }
            }
        }
    }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob mate) {
        CompanionEntity child = new CompanionEntity(com.vitalik.aicompanion.registry.ModEntities.COMPANION.get(), level);
        child.randomizeIdentity();
        child.setBaby(true);
        return child;
    }

    public String getResidentName() { return residentName; }
    public String getProfession() { return profession; }
    public String getPersonality() { return personality; }
    public int getSkinVariant() { return skinVariant; }
    public int getHunger() { return hunger; }
    public int getHappiness() { return happiness; }
    public int getSocialNeed() { return socialNeed; }
    public String getCurrentOrder() { return currentOrder; }
    public void setProfession(String value) { profession = value; }
    public void setHomePos(BlockPos value) { homePos = value; }
    public void setOrder(String value) { currentOrder = value; playerCommanded = true; workCooldown = 0; }
    public void clearOrder() { currentOrder = "Самостійне життя"; playerCommanded = false; }
    public String getAssignedCity() { return assignedCity; }
    public String getResourceOrder() { return resourceOrder; }

    public String getResidentSummary() {
        return residentName + " | " + profession + " | " + personality
            + " | Їжа: " + hunger + "% | Настрій: " + happiness + "% | Завдання: " + currentOrder;
    }

    @Override
    public net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
        if (level().isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) {
            ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty()) {
                int before = held.getCount();
                ItemStack remainder = backpack.addItem(held.copy());
                int moved = before - remainder.getCount();
                held.shrink(moved);
                player.setItemInHand(hand, held);
                player.sendSystemMessage(Component.literal(residentName + ": Поклав у рюкзак " + moved
                    + " предмет(ів). Зараз у мене: " + getBackpackSummary()));
            } else player.sendSystemMessage(Component.literal(residentName + ": " + getBackpackSummary()));
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer,
                new SimpleMenuProvider((id, inventory, viewer) -> new ResidentMenu(id, inventory, this),
                    Component.literal(residentName)), buffer -> buffer.writeVarInt(getId()));
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    public void applyPlayerOrder(Player player, int order) {
        if (player == null || player.level() != level()) return;
        switch (order) {
            case 0 -> { followTarget = player.getUUID(); currentOrder = "Йде за гравцем"; getNavigation().moveTo(player, 1.05D); }
            case 1 -> { followTarget = null; currentOrder = "Чекає тут"; getNavigation().stop(); }
            case 2 -> { followTarget = null; profession = "Лісоруб"; currentOrder = "Добуває деревину"; workTarget = null; getNavigation().stop(); }
            case 3 -> { followTarget = null; profession = "Шахтар"; currentOrder = "Добуває камінь"; workTarget = null; getNavigation().stop(); }
            case 4 -> { followTarget = null; profession = "Фермер"; currentOrder = "Працює на фермі"; workTarget = null; getNavigation().stop(); }
            case 5 -> { followTarget = null; profession = "Будівельник"; currentOrder = "Будує хатину"; buildStep = 0; getNavigation().stop(); }
            case 6 -> { followTarget = null; currentOrder = "Самостійне життя"; getNavigation().stop(); }
            case 7 -> {
                player.sendSystemMessage(Component.literal("§6Жителі поруч:"));
                for (var loaded : ((ServerLevel) level()).getAllEntities()) {
                    if (loaded instanceof CompanionEntity resident && resident.isAlive()) {
                        player.sendSystemMessage(Component.literal("• " + resident.getResidentSummary()));
                    }
                }
            }
            case 8 -> player.sendSystemMessage(Component.literal("§6" + getResidentSummary() + "\nРюкзак: " + getBackpackSummary()));
            case 9 -> { followTarget = null; profession = "Будівельник"; currentOrder = "Будує хатину"; buildStep = 0; getNavigation().stop(); }
            case 10 -> { followTarget = null; profession = "Фермер"; currentOrder = "Працює на фермі"; workTarget = null; getNavigation().stop(); }
            case 11 -> { followTarget = null; profession = "Будівельник"; currentOrder = "Будує склад"; buildStep = 0; getNavigation().stop(); }
            case 12 -> { workCenter = player.blockPosition(); assignedCity = "Місто " + workCenter.getX() + ", " + workCenter.getZ(); workTarget = null; player.sendSystemMessage(Component.literal("§a" + residentName + " призначений до " + assignedCity + ". Зона: 24 блоки.")); }
            case 13 -> { workCenter = null; assignedCity = ""; workTarget = null; currentOrder = "Самостійне життя"; }
            case 14 -> setResourceAssignment(player, "Деревина", "Лісоруб");
            case 15 -> setResourceAssignment(player, "Камінь", "Шахтар");
            case 16 -> setResourceAssignment(player, "Вугілля", "Шахтар");
            case 17 -> setResourceAssignment(player, "Залізо", "Шахтар");
            case 18 -> setResourceAssignment(player, "Мідь", "Шахтар");
            case 19 -> setResourceAssignment(player, "Золото", "Шахтар");
            case 20 -> setResourceAssignment(player, "Редстоун", "Шахтар");
            case 21 -> setResourceAssignment(player, "Алмази", "Шахтар");
        }
        if (order >= 0 && order <= 11) player.sendSystemMessage(Component.literal("§a" + residentName + ": §f" + currentOrder));
    }

    private void setResourceAssignment(Player player, String resource, String job) {
        resourceOrder = resource; profession = job; currentOrder = "Добуває: " + resource; followTarget = null; workTarget = null; workProgress = 0; getNavigation().stop();
        if (workCenter == null) player.sendSystemMessage(Component.literal("§cСпочатку признач жителя до міста у вкладці Місто."));
        else player.sendSystemMessage(Component.literal("§a" + residentName + " добуватиме " + resource + " у " + assignedCity + "."));
    }

    private void processWorkOrder() {
        if (workTarget == null || !isValidWorkTarget(workTarget)) {
            workTarget = findWorkTarget();
            workProgress = 0;
            if (workTarget == null) {
                getNavigation().stop();
                return;
            }
        }

        // Stand beside the block, never on top of the trunk or inside the tree.
        BlockPos stand = findStandingPosition(workTarget);
        if (stand == null) {
            workTarget = null;
            return;
        }
        if (distanceToSqr(Vec3.atCenterOf(stand)) > 2.8D) {
            getNavigation().moveTo(stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0.85D);
            return;
        }
        getNavigation().stop();

        BlockState state = level().getBlockState(workTarget);
        if (state.isAir()) { workTarget = null; workProgress = 0; return; }

        ItemStack tool = findWorkTool(state);
        boolean needsPickaxe = !resourceOrder.equals("Деревина");
        if (needsPickaxe && tool.isEmpty()) {
            // No pickaxe: don't pretend to mine stone with bare hands.
            if (tickCount % 100 == 0) level().getPlayers(p -> p.distanceToSqr(this) < 64).forEach(p -> p.sendSystemMessage(Component.literal("§c" + residentName + " потрібна кирка.")));
            return;
        }

        float hardness = state.getDestroySpeed(level(), workTarget);
        if (hardness < 0) { workTarget = null; return; }
        if (workRequiredTicks <= 0) {
            float speed = tool.isEmpty() ? 1.0F : Math.max(1.0F, tool.getDestroySpeed(state));
            workRequiredTicks = Math.max(8, (int)(Math.max(0.2F, hardness) * 30.0F / speed));
        }
        workProgress++;
        if (workProgress < workRequiredTicks) return;

        ItemStack oldHand = getMainHandItem().copy();
        boolean equippedTool = !tool.isEmpty();
        if (equippedTool) {
            int toolSlot = findBackpackSlot(tool);
            if (toolSlot >= 0) {
                ItemStack movedTool = backpack.removeItem(toolSlot, 1);
                setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, movedTool);
            }
        }

        BlockPos mined = workTarget;
        boolean drops = level().destroyBlock(mined, true, this);
        if (equippedTool) {
            ItemStack used = getMainHandItem();
            if (!used.isEmpty() && used.isDamageableItem()) used.hurtAndBreak(1, this, entity -> {});
            if (!used.isEmpty()) {
                ItemStack remainder = backpack.addItem(used);
                if (!remainder.isEmpty()) spawnAtLocation(remainder);
            }
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, oldHand);
            backpack.setChanged();
        }
        workTarget = null;
        workProgress = 0;
        workRequiredTicks = 0;
        collectNearbyDrops();
    }

    private boolean isValidWorkTarget(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        if (currentOrder.equals("Працює на фермі")) {
            return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
        }
        return isWantedResource(state);
    }

    private boolean isMineableStone(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.DEEPSLATE)
            || state.is(Blocks.COBBLED_DEEPSLATE) || state.is(Blocks.ANDESITE)
            || state.is(Blocks.DIORITE) || state.is(Blocks.GRANITE);
    }

    private BlockPos findStandingPosition(BlockPos target) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos candidate : List.of(target.north(), target.south(), target.east(), target.west())) {
            BlockPos feet = new BlockPos(candidate.getX(), target.getY(), candidate.getZ());
            if (!level().getBlockState(feet).isAir() || !level().getBlockState(feet.above()).isAir()) continue;
            if (!level().getBlockState(feet.below()).isSolid()) continue;
            double d = feet.distToCenterSqr(position());
            if (d < bestDistance) { bestDistance = d; best = feet; }
        }
        return best;
    }

    private ItemStack findWorkTool(BlockState state) {
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (stack.isEmpty() || !stack.isDamageableItem()) continue;
            String name = stack.getDescriptionId();
            if (resourceOrder.equals("Деревина") && name.contains("_axe")) return stack;
            if (!resourceOrder.equals("Деревина") && name.contains("_pickaxe")) return stack;
        }
        return ItemStack.EMPTY;
    }

    private int findBackpackSlot(ItemStack target) {
        for (int i = 0; i < backpack.getContainerSize(); i++)
            if (backpack.getItem(i) == target || ItemStack.isSameItemSameTags(backpack.getItem(i), target)) return i;
        return -1;
    }

    private boolean isWantedResource(BlockState state) {
        return switch (resourceOrder) {
            case "Деревина" -> state.is(BlockTags.LOGS);
            case "Камінь" -> isMineableStone(state);
            case "Вугілля" -> state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE);
            case "Залізо" -> state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE);
            case "Мідь" -> state.is(Blocks.COPPER_ORE) || state.is(Blocks.DEEPSLATE_COPPER_ORE);
            case "Золото" -> state.is(Blocks.GOLD_ORE) || state.is(Blocks.DEEPSLATE_GOLD_ORE);
            case "Редстоун" -> state.is(Blocks.REDSTONE_ORE) || state.is(Blocks.DEEPSLATE_REDSTONE_ORE);
            case "Алмази" -> state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE);
            default -> false;
        };
    }

    private BlockPos findWorkTarget() {
        if (workCenter == null) return null;
        BlockPos best = null; double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(workCenter.offset(-24,-16,-24), workCenter.offset(24,16,24))) {
            BlockState state = level().getBlockState(pos);
            if (!isWantedResource(state) || state.hasBlockEntity()) continue;
            if (findStandingPosition(pos) == null) continue;
            double distance = pos.distToCenterSqr(position());
            if (distance < bestDistance) { bestDistance = distance; best = pos.immutable(); }
        }
        return best;
    }

    private void plantNearbyCrop() {
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack seed = backpack.getItem(i);
            net.minecraft.world.level.block.Block cropBlock = null;
            if (seed.is(net.minecraft.world.item.Items.WHEAT_SEEDS)) cropBlock = Blocks.WHEAT;
            else if (seed.is(net.minecraft.world.item.Items.CARROT)) cropBlock = Blocks.CARROTS;
            else if (seed.is(net.minecraft.world.item.Items.POTATO)) cropBlock = Blocks.POTATOES;
            else if (seed.is(net.minecraft.world.item.Items.BEETROOT_SEEDS)) cropBlock = Blocks.BEETROOTS;
            if (cropBlock == null || seed.isEmpty()) continue;
            BlockPos origin = blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-5,-1,-5), origin.offset(5,1,5))) {
                if (level().getBlockState(pos).is(Blocks.FARMLAND) && level().getBlockState(pos.above()).isAir()) {
                    level().setBlock(pos.above(), cropBlock.defaultBlockState(), 3);
                    seed.shrink(1);
                    backpack.setChanged();
                    return;
                }
            }
        }
    }

    private void collectNearbyDrops() {
        for (ItemEntity item : level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(2.0D), ItemEntity::isAlive)) {
            ItemStack remainder = backpack.addItem(item.getItem().copy());
            if (remainder.isEmpty()) item.discard(); else item.setItem(remainder);
        }
    }

    private void buildShelterStep() {
        if (buildStep >= 20) { currentOrder = "Самостійне життя"; return; }
        int[][] offsets = {{-2,0,-2},{-2,0,-1},{-2,0,0},{-2,0,1},{-2,0,2},{2,0,-2},{2,0,-1},{2,0,0},{2,0,1},{2,0,2},{-1,0,-2},{0,0,-2},{1,0,-2},{-1,0,2},{0,0,2},{1,0,2},{-2,1,-2},{2,1,-2},{-2,1,2},{2,1,2}};
        BlockPos target = blockPosition().offset(offsets[buildStep][0], offsets[buildStep][1], offsets[buildStep][2]);
        if (!level().getBlockState(target).canBeReplaced()) { buildStep++; return; }
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) continue;
            BlockState placed = blockItem.getBlock().defaultBlockState();
            if (!placed.blocksMotion() || placed.hasBlockEntity() || !placed.canSurvive(level(), target)) continue;
            if (level().setBlock(target, placed, 3)) { stack.shrink(1); backpack.setChanged(); buildStep++; return; }
        }
        currentOrder = "Добуває деревину"; profession = "Лісоруб"; workTarget = null;
    }

    private void eatFromBackpack() {
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (stack.isEmpty() || !stack.isEdible()) continue;
            net.minecraft.world.food.FoodProperties food = stack.getFoodProperties(this);
            if (food == null) continue;
            hunger = Math.min(100, hunger + food.getNutrition() * 10);
            happiness = Math.min(100, happiness + 3);
            stack.shrink(1);
            backpack.setChanged();
            return;
        }
    }

    private String getBackpackSummary() {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (!stack.isEmpty()) { if (result.length() > 0) result.append(", "); result.append(stack.getCount()).append("x ").append(stack.getHoverName().getString()); }
        }
        return result.length() == 0 ? "порожній" : result.toString();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("ResidentName", residentName);
        tag.putString("Profession", profession);
        tag.putString("Personality", personality);
        tag.putInt("SkinVariant", skinVariant);
        tag.putInt("Hunger", hunger);
        tag.putInt("Happiness", happiness);
        tag.putInt("SocialNeed", socialNeed);
        tag.putInt("WorkCooldown", workCooldown);
        tag.putInt("SleepCooldown", sleepCooldown);
        tag.putInt("BreedingCooldown", breedingCooldown);
        tag.putString("CurrentOrder", currentOrder);
        tag.putBoolean("PlayerCommanded", playerCommanded);
        tag.putString("AssignedCity", assignedCity);
        tag.putString("ResourceOrder", resourceOrder);
        if (workCenter != null) tag.putLong("WorkCenter", workCenter.asLong());
        if (partner != null) tag.putUUID("Partner", partner);
        if (followTarget != null) tag.putUUID("FollowTarget", followTarget);
        net.minecraft.nbt.ListTag relationTag = new net.minecraft.nbt.ListTag();
        for (Map.Entry<UUID, Integer> relation : relationships.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Resident", relation.getKey());
            entry.putInt("Bond", relation.getValue());
            relationTag.add(entry);
        }
        tag.put("Relationships", relationTag);
        net.minecraft.nbt.ListTag inventoryTag = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (!stack.isEmpty()) { CompoundTag itemTag = new CompoundTag(); itemTag.putByte("Slot", (byte)i); stack.save(itemTag); inventoryTag.add(itemTag); }
        }
        tag.put("ResidentInventory", inventoryTag);
        if (homePos != null) tag.putLong("HomePos", homePos.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        residentName = tag.getString("ResidentName");
        profession = tag.contains("Profession") ? tag.getString("Profession") : "Безробітний";
        personality = tag.contains("Personality") ? tag.getString("Personality") : "Доброзичливий";
        skinVariant = tag.getInt("SkinVariant");
        hunger = tag.contains("Hunger") ? tag.getInt("Hunger") : 100;
        happiness = tag.contains("Happiness") ? tag.getInt("Happiness") : 70;
        socialNeed = tag.contains("SocialNeed") ? tag.getInt("SocialNeed") : 50;
        workCooldown = tag.getInt("WorkCooldown");
        sleepCooldown = tag.getInt("SleepCooldown");
        breedingCooldown = tag.getInt("BreedingCooldown");
        currentOrder = tag.contains("CurrentOrder") ? tag.getString("CurrentOrder") : "Самостійне життя";
        playerCommanded = tag.getBoolean("PlayerCommanded");
        assignedCity = tag.getString("AssignedCity");
        resourceOrder = tag.contains("ResourceOrder") ? tag.getString("ResourceOrder") : "Деревина";
        workCenter = tag.contains("WorkCenter") ? BlockPos.of(tag.getLong("WorkCenter")) : null;
        partner = tag.hasUUID("Partner") ? tag.getUUID("Partner") : null;
        followTarget = tag.hasUUID("FollowTarget") ? tag.getUUID("FollowTarget") : null;
        relationships.clear();
        net.minecraft.nbt.ListTag relationTag = tag.getList("Relationships", 10);
        for (int i = 0; i < relationTag.size(); i++) {
            CompoundTag entry = relationTag.getCompound(i);
            if (entry.hasUUID("Resident")) relationships.put(entry.getUUID("Resident"), entry.getInt("Bond"));
        }
        homePos = tag.contains("HomePos") ? BlockPos.of(tag.getLong("HomePos")) : null;
        for (int i = 0; i < backpack.getContainerSize(); i++) backpack.setItem(i, ItemStack.EMPTY);
        net.minecraft.nbt.ListTag inventoryTag = tag.getList("ResidentInventory", 10);
        for (int i = 0; i < inventoryTag.size(); i++) { CompoundTag itemTag = inventoryTag.getCompound(i); int slot = itemTag.getByte("Slot") & 255; if (slot < backpack.getContainerSize()) backpack.setItem(slot, ItemStack.of(itemTag)); }
        if (!residentName.isBlank()) {
            setCustomName(Component.literal(residentName));
            setCustomNameVisible(true);
        }
    }

    private static class SocialGoal extends Goal {
        private final CompanionEntity resident;
        SocialGoal(CompanionEntity resident) { this.resident = resident; setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            return resident.level().isDay() && resident.socialNeed > 60 && !resident.isBaby()
                && resident.getPose() != Pose.SLEEPING;
        }
        @Override public boolean canContinueToUse() { return canUse() && resident.getNavigation().isInProgress(); }
        @Override public void start() {
            Vec3 pos = DefaultRandomPos.getPos(resident, 8, 4);
            if (pos != null) resident.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.8D);
        }
    }
}
