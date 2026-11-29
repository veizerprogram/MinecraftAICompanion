package com.vitalik.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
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

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
    }

    @Override
    public void finalizeSpawn(ServerLevel level, net.minecraft.world.DifficultyInstance difficulty,
                               net.minecraft.world.entity.MobSpawnType reason,
                               net.minecraft.world.entity.SpawnGroupData data,
                               CompoundTag tag) {
        super.finalizeSpawn(level, difficulty, reason, data, tag);
        if (residentName.isBlank()) randomizeIdentity();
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
        Vec3 target = DefaultRandomPos.getPos(this, 12, 5);
        if (target != null) getNavigation().moveTo(target.x, target.y, target.z, 0.8D);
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
        if (partner == null && other.partner == null && !personality.equals("Сором'язливий")
                && !other.personality.equals("Сором'язливий")) {
            partner = other.getUUID();
            other.partner = getUUID();
        }
        if (partner != null && partner.equals(other.getUUID()) && breedingCooldown == 0
                && other.breedingCooldown == 0 && getRandom().nextInt(80) == 0) {
            long adults = level().getEntitiesOfClass(CompanionEntity.class, getBoundingBox().inflate(32),
                resident -> resident.isAlive() && !resident.isBaby()).size();
            if (adults < 20) {
                CompanionEntity baby = getBreedOffspring((ServerLevel) level(), other);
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
        CompanionEntity child = new CompanionEntity(net.minecraft.world.entity.EntityType.VILLAGER == null
                ? null : com.vitalik.aicompanion.registry.ModEntities.COMPANION.get(), level);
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

    public String getResidentSummary() {
        return residentName + " | " + profession + " | " + personality
            + " | Їжа: " + hunger + "% | Настрій: " + happiness + "% | Завдання: " + currentOrder;
    }

    @Override
    public net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
        if (level().isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
        player.sendSystemMessage(Component.literal("§6" + residentName + "§f — " + profession
            + "\nХарактер: " + personality + " | Їжа: " + hunger + "% | Настрій: " + happiness + "%"
            + "\nЗавдання: " + currentOrder
            + "\nПоки що керування доступне через меню цивілізації, яке додаємо наступним етапом."));
        return net.minecraft.world.InteractionResult.CONSUME;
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
        if (partner != null) tag.putUUID("Partner", partner);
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
        partner = tag.hasUUID("Partner") ? tag.getUUID("Partner") : null;
        homePos = tag.contains("HomePos") ? BlockPos.of(tag.getLong("HomePos")) : null;
        if (!residentName.isBlank()) {
            setCustomName(Component.literal(residentName));
            setCustomNameVisible(true);
        }
    }

    private static class SocialGoal extends Goal {
        private final CompanionEntity resident;
        SocialGoal(CompanionEntity resident) { this.resident = resident; setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            return !resident.level().isDay() == false && resident.socialNeed > 60 && !resident.isBaby()
                && resident.getPose() != Pose.SLEEPING;
        }
        @Override public boolean canContinueToUse() { return canUse() && resident.getNavigation().isInProgress(); }
        @Override public void start() {
            Vec3 pos = DefaultRandomPos.getPos(resident, 8, 4);
            if (pos != null) resident.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.8D);
        }
    }
}
