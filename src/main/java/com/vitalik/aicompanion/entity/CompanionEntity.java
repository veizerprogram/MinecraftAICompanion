package com.vitalik.aicompanion.entity;

import com.vitalik.aicompanion.ChattyAIConfig;
import com.vitalik.aicompanion.ChattyBrain;
import com.vitalik.aicompanion.ChattyMemoryStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.UUID;

public class CompanionEntity extends PathfinderMob {
    private UUID ownerUUID;
    private boolean staying = false;
    private String lastObservedChat = "";
    private final Deque<String> conversationMemory = new ArrayDeque<>();
    private final Deque<String> heardMessages = new ArrayDeque<>();
    private int lastAutonomyCheckTick = 0;
    private boolean exploring = false;
    private Vec3 lastObservedOwnerPosition;
    private boolean memoryLoaded = false;
    private final SimpleContainer backpack = new SimpleContainer(18);
    private ResourceTask resourceTask = ResourceTask.NONE;
    private BlockPos resourceTarget;
    private int gatheredCount;

    private enum ResourceTask { NONE, WOOD, STONE, IRON, COAL }

    public CompanionEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setCanPickUpLoot(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 30.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.30D)
                .add(Attributes.ATTACK_DAMAGE, 5.0D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.ARMOR, 2.0D);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15D, true));
        this.goalSelector.addGoal(3, new FollowOwnerGoal(this, 1.08D, 5.5F, 2.7F));

        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.65D) {
            @Override
            public boolean canUse() {
                if (ownerUUID == null || staying || exploring) return false;
                Player owner = CompanionEntity.this.level().getPlayerByUUID(ownerUUID);
                if (owner == null || !owner.isAlive()) return false;
                double distance = CompanionEntity.this.distanceToSqr(owner);
                return distance > 4.5D * 4.5D && distance < 9.0D * 9.0D
                        && CompanionEntity.this.getRandom().nextInt(4) == 0
                        && super.canUse();
            }
        });

        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Monster.class, true));
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (this.level().isClientSide) return InteractionResult.SUCCESS;

        if (player.isShiftKeyDown()) {
            if (isOwnedBy(player)) {
                setStaying(!staying);
                player.sendSystemMessage(Component.literal(staying
                        ? "Chatty: Добре, залишаюся тут."
                        : "Chatty: Гаразд, я з тобою!"));
            } else {
                player.sendSystemMessage(Component.literal("Chatty: Спочатку познайомимось?"));
            }
            return InteractionResult.CONSUME;
        }

        if (ownerUUID == null) {
            ownerUUID = player.getUUID();
            ensureMemoryLoaded();
            rememberFact("relationship", "Власник Chatty: " + player.getName().getString());
            rememberEvent("Ми познайомилися та стали напарниками.");
            player.sendSystemMessage(Component.literal("Chatty: Привіт! Відтепер ми команда."));
        } else if (isOwnedBy(player)) {
            int moved = acceptItemFromOwner(player, hand);
            if (moved > 0) {
                player.sendSystemMessage(Component.literal("Chatty: Дякую! Поклав " + moved
                        + " предмет(ів) у свій рюкзак. Тепер у мене: " + getBackpackSummary()));
            } else {
                player.sendSystemMessage(Component.literal(staying
                        ? "Chatty: Я поки охороняю це місце. Мій рюкзак: " + getBackpackSummary()
                        : "Chatty: Я поруч. Мій рюкзак: " + getBackpackSummary()));
            }
        } else {
            player.sendSystemMessage(Component.literal("Chatty: Я вже маю напарника."));
        }
        return InteractionResult.CONSUME;
    }

    public boolean isOwnedBy(Player player) {
        return ownerUUID != null && ownerUUID.equals(player.getUUID());
    }

    public UUID getOwnerUUID() {
        return ownerUUID;
    }

    public void rememberChat(String message) {
        if (message == null || message.isBlank()) return;
        ensureMemoryLoaded();
        lastObservedChat = message.length() > 1000 ? message.substring(0, 1000) : message;
        addMemory("Ти: " + lastObservedChat);
        ChattyMemoryStore.append(this, "owner_chat", lastObservedChat);
    }

    public void rememberHeardMessage(String speaker, String message) {
        if (speaker == null || message == null || message.isBlank()) return;
        ensureMemoryLoaded();
        String safeMessage = message.length() > 500 ? message.substring(0, 500) : message;
        String entry = speaker + ": " + safeMessage;
        heardMessages.addLast(entry);
        trim(heardMessages, 128);
        ChattyMemoryStore.append(this, "overheard", entry);
    }

    public void rememberAssistantMessage(String message) {
        if (message == null || message.isBlank()) return;
        ensureMemoryLoaded();
        String safe = message.length() > 1000 ? message.substring(0, 1000) : message;
        addMemory("Chatty: " + safe);
        ChattyMemoryStore.append(this, "assistant", safe);
    }

    public void rememberFact(String type, String text) {
        if (text == null || text.isBlank()) return;
        String safeType = switch (type == null ? "" : type.toLowerCase(java.util.Locale.ROOT)) {
            case "goal", "relationship", "lesson", "preference", "event" -> type.toLowerCase(java.util.Locale.ROOT);
            default -> "event";
        };
        ensureMemoryLoaded();
        String safe = text.length() > 1200 ? text.substring(0, 1200) : text;
        addMemory("[" + safeType + "] " + safe);
        ChattyMemoryStore.append(this, safeType, safe);
    }

    public void rememberEvent(String text) {
        rememberFact("event", text);
    }

    private void ensureMemoryLoaded() {
        if (memoryLoaded || this.level().isClientSide) return;
        memoryLoaded = true;
        java.util.List<ChattyMemoryStore.MemoryRecord> archived = ChattyMemoryStore.load(this);
        if (archived.isEmpty()) return;

        conversationMemory.clear();
        heardMessages.clear();
        for (ChattyMemoryStore.MemoryRecord record : archived) {
            switch (record.type()) {
                case "owner_chat" -> addMemory("Ти: " + record.text());
                case "assistant" -> addMemory("Chatty: " + record.text());
                case "overheard" -> {
                    heardMessages.addLast(record.text());
                    trim(heardMessages, 128);
                }
                case "goal", "relationship", "lesson", "preference", "event" ->
                        addMemory("[" + record.type() + "] " + record.text());
                default -> addMemory(record.text());
            }
        }
    }

    private void addMemory(String entry) {
        conversationMemory.addLast(entry.length() > 1400 ? entry.substring(0, 1400) : entry);
        trim(conversationMemory, ChattyMemoryStore.MAX_RAM_RECORDS);
    }

    private static void trim(Deque<String> entries, int max) {
        while (entries.size() > max) entries.removeFirst();
    }

    public String getConversationContext() {
        ensureMemoryLoaded();
        StringBuilder result = new StringBuilder();
        Iterator<String> iterator = conversationMemory.descendingIterator();
        while (iterator.hasNext()) {
            String entry = iterator.next();
            if (result.length() + entry.length() + 1 > 16000) break;
            if (result.length() > 0) result.insert(0, "\n");
            result.insert(0, entry);
        }
        return result.toString();
    }

    public String getHeardMessagesContext() {
        ensureMemoryLoaded();
        return String.join("\n", heardMessages);
    }

    public String observeOwnerMovement(Player owner) {
        Vec3 current = owner.position();
        if (lastObservedOwnerPosition == null) {
            lastObservedOwnerPosition = current;
            return "перше спостереження";
        }
        Vec3 delta = current.subtract(lastObservedOwnerPosition);
        lastObservedOwnerPosition = current;
        return String.format(java.util.Locale.ROOT, "ΔX %.1f, ΔY %.1f, ΔZ %.1f; пройдена відстань %.1f блоків",
                delta.x, delta.y, delta.z, Math.sqrt(delta.horizontalDistanceSqr() + delta.y * delta.y));
    }


    public String getNearbyResourceSummary() {
        int wood = 0, stone = 0, iron = 0, coal = 0;
        BlockPos origin = blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.getX() - 8, origin.getY() - 4, origin.getZ() - 8,
                origin.getX() + 8, origin.getY() + 4, origin.getZ() + 8)) {
            BlockState state = level().getBlockState(pos);
            if (state.is(BlockTags.LOGS)) wood++;
            else if (state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE)) iron++;
            else if (state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE)) coal++;
            else if (state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE)
                    || state.is(Blocks.DEEPSLATE) || state.is(Blocks.COBBLED_DEEPSLATE)) stone++;
        }
        return "деревина: " + wood + ", камінь: " + stone + ", залізна руда: " + iron + ", вугілля: " + coal;
    }

    public String getBackpackSummary() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (!stack.isEmpty()) {
                if (out.length() > 0) out.append(", ");
                out.append(stack.getCount()).append("x ").append(stack.getHoverName().getString());
            }
        }
        ItemStack hand = getMainHandItem();
        if (!hand.isEmpty()) {
            if (out.length() > 0) out.append(", ");
            out.append("у руці: ").append(hand.getCount()).append("x ").append(hand.getHoverName().getString());
        }
        return out.length() == 0 ? "порожній" : out.toString();
    }

    public boolean startGathering(String resourceName) {
        ResourceTask requested = switch (resourceName == null ? "" : resourceName.toLowerCase(java.util.Locale.ROOT)) {
            case "wood", "дерево", "деревина" -> ResourceTask.WOOD;
            case "stone", "камінь" -> ResourceTask.STONE;
            case "iron", "залізо", "руда" -> ResourceTask.IRON;
            case "coal", "вугілля" -> ResourceTask.COAL;
            default -> ResourceTask.NONE;
        };
        if (requested == ResourceTask.NONE) return false;
        BlockPos target = findNearestResource(requested);
        if (target == null) return false;
        resourceTask = requested;
        resourceTarget = target;
        gatheredCount = 0;
        staying = false;
        exploring = false;
        getNavigation().stop();
        getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
        return true;
    }


    public int acceptItemFromOwner(Player owner, InteractionHand hand) {
        if (owner == null || !isOwnedBy(owner)) return 0;
        ItemStack held = owner.getItemInHand(hand);
        if (held.isEmpty()) return 0;
        int before = held.getCount();
        ItemStack remainder = backpack.addItem(held.copy());
        int moved = before - remainder.getCount();
        if (moved > 0) {
            held.shrink(moved);
            owner.setItemInHand(hand, held);
            backpack.setChanged();
        }
        return moved;
    }

    public int returnBackpackToOwner(Player owner) {
        if (owner == null || !isOwnedBy(owner)) return 0;
        int returned = 0;
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (stack.isEmpty()) continue;
            ItemStack offered = stack.copy();
            int before = offered.getCount();
            owner.getInventory().add(offered);
            int moved = before - offered.getCount();
            if (moved > 0) {
                backpack.setItem(i, offered);
                returned += moved;
            }
        }
        backpack.setChanged();
        return returned;
    }

    public boolean placeBlockNearOwner(Player owner) {
        if (owner == null || owner.level() != level() || backpack.isEmpty()) return false;
        BlockPos target = owner.blockPosition().relative(owner.getDirection().getOpposite());
        if (!level().getBlockState(target).canBeReplaced()) return false;
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (!(stack.getItem() instanceof BlockItem blockItem)) continue;
            BlockState state = blockItem.getBlock().defaultBlockState();
            if (state.hasBlockEntity() || !state.blocksMotion() || !state.canSurvive(level(), target)) continue;
            if (level().setBlock(target, state, 3)) {
                stack.shrink(1);
                backpack.setChanged();
                return true;
            }
        }
        return false;
    }

    public boolean useFoodFromBackpack() {
        if (getHealth() >= getMaxHealth() - 1.0F) return false;
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (stack.isEmpty() || !stack.isEdible()) continue;
            net.minecraft.world.food.FoodProperties food = stack.getFoodProperties(this);
            if (food == null) continue;
            float healing = Math.max(1.0F, food.getNutrition() * 0.5F);
            stack.shrink(1);
            heal(healing);
            backpack.setChanged();
            return true;
        }
        return false;
    }

    private BlockPos findNearestResource(ResourceTask task) {
        BlockPos origin = blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.getX() - 12, origin.getY() - 5, origin.getZ() - 12,
                origin.getX() + 12, origin.getY() + 5, origin.getZ() + 12)) {
            BlockState state = level().getBlockState(pos);
            if (!isWantedResource(state, task) || state.hasBlockEntity()
                    || state.getDestroySpeed(level(), pos) < 0.0F) continue;
            double distance = pos.distToCenterSqr(position());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = pos.immutable();
            }
        }
        return best;
    }

    private boolean isWantedResource(BlockState state, ResourceTask task) {
        return switch (task) {
            case WOOD -> state.is(BlockTags.LOGS);
            case STONE -> state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE)
                    || state.is(Blocks.DEEPSLATE) || state.is(Blocks.COBBLED_DEEPSLATE);
            case IRON -> state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE);
            case COAL -> state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE);
            default -> false;
        };
    }

    private boolean hasCorrectTool(BlockState state) {
        if (getMainHandItem().isCorrectToolForDrops(state)) return true;
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            if (backpack.getItem(i).isCorrectToolForDrops(state)) return true;
        }
        return false;
    }

    private void equipCorrectTool(BlockState state) {
        if (getMainHandItem().isCorrectToolForDrops(state)) return;
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack candidate = backpack.getItem(i);
            if (!candidate.isEmpty() && candidate.isCorrectToolForDrops(state)) {
                ItemStack oldHand = getMainHandItem().copy();
                if (!oldHand.isEmpty() && !backpack.canAddItem(oldHand)) return;
                if (!oldHand.isEmpty()) backpack.addItem(oldHand);
                setItemSlot(EquipmentSlot.MAINHAND, candidate.copy());
                backpack.setItem(i, ItemStack.EMPTY);
                backpack.setChanged();
                return;
            }
        }
    }

    private void collectNearbyDrops() {
        for (ItemEntity drop : level().getEntitiesOfClass(
                ItemEntity.class, getBoundingBox().inflate(1.5D), ItemEntity::isAlive)) {
            ItemStack remaining = backpack.addItem(drop.getItem().copy());
            if (remaining.isEmpty()) drop.discard();
            else drop.setItem(remaining);
        }
    }

    private void tickResourceTask() {
        if (resourceTask == ResourceTask.NONE) return;
        if (resourceTarget == null || !isWantedResource(level().getBlockState(resourceTarget), resourceTask)) {
            resourceTarget = findNearestResource(resourceTask);
            if (resourceTarget == null) {
                finishResourceTask("Поруч більше немає потрібних ресурсів. У рюкзаку: " + getBackpackSummary());
                return;
            }
        }

        BlockState state = level().getBlockState(resourceTarget);
        boolean needsTool = resourceTask != ResourceTask.WOOD;
        if (needsTool && !hasCorrectTool(state)) {
            finishResourceTask("Для цього ресурсу потрібен відповідний інструмент. У мене його немає.");
            return;
        }
        equipCorrectTool(state);
        double distance = distanceToSqr(
                resourceTarget.getX() + 0.5D, resourceTarget.getY() + 0.5D, resourceTarget.getZ() + 0.5D);
        if (distance > 4.0D) {
            getNavigation().moveTo(resourceTarget.getX() + 0.5D, resourceTarget.getY(),
                    resourceTarget.getZ() + 0.5D, 1.0D);
            return;
        }

        BlockPos mined = resourceTarget;
        if (level().destroyBlock(mined, true, this)) {
            gatheredCount++;
            collectNearbyDrops();
            resourceTarget = null;
            if (gatheredCount >= 8) {
                finishResourceTask("Зібрав " + gatheredCount + " блоків. Мій рюкзак: " + getBackpackSummary());
            }
        } else {
            finishResourceTask("Не вдалося добути цей блок.");
        }
    }

    private void finishResourceTask(String message) {
        resourceTask = ResourceTask.NONE;
        resourceTarget = null;
        getNavigation().stop();
        Player owner = ownerUUID == null ? null : level().getPlayerByUUID(ownerUUID);
        if (owner != null) owner.sendSystemMessage(Component.literal("Chatty: " + message));
    }

    public String getLastObservedChat() {
        return lastObservedChat;
    }

    public boolean isStaying() {
        return staying;
    }

    public void setStaying(boolean staying) {
        this.staying = staying;
        this.exploring = false;
        this.resourceTask = ResourceTask.NONE;
        this.resourceTarget = null;
        this.getNavigation().stop();
    }

    public void followOwner() {
        this.staying = false;
        this.exploring = false;
        this.resourceTask = ResourceTask.NONE;
        this.resourceTarget = null;
        this.getNavigation().stop();
    }

    public boolean exploreNearby() {
        this.staying = false;
        this.resourceTask = ResourceTask.NONE;
        this.resourceTarget = null;
        this.getNavigation().stop();
        Vec3 target = DefaultRandomPos.getPos(this, 8, 5);
        if (target == null) return false;
        boolean started = this.getNavigation().moveTo(target.x, target.y, target.z, 0.9D);
        this.exploring = started;
        return started;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || ownerUUID == null) return;
        if (this.tickCount % 10 == 0) collectNearbyDrops();
        if (resourceTask != ResourceTask.NONE) {
            if (this.tickCount % 5 == 0) tickResourceTask();
            return;
        }
        if (staying || this.tickCount % 20 != 0) return;
        if (exploring && !this.getNavigation().isInProgress()) exploring = false;

        int intervalTicks = ChattyAIConfig.AUTONOMY_INTERVAL_SECONDS.get() * 20;
        if (this.tickCount - lastAutonomyCheckTick < intervalTicks) return;
        lastAutonomyCheckTick = this.tickCount;

        Player owner = this.level().getPlayerByUUID(ownerUUID);
        if (owner instanceof ServerPlayer serverPlayer && owner.isAlive()
                && this.distanceToSqr(owner) <= 24.0D * 24.0D) {
            if (ChattyBrain.isConfigured()) {
                ChattyBrain.thinkAutonomously(this, serverPlayer);
            } else if (this.getRandom().nextInt(3) == 0) {
                String[] suggestions = {
                        "Може, дослідимо околиці? Раптом знайдемо щось цікаве.",
                        "Як щодо невеликої пригоди? Я готовий вирушати.",
                        "Можемо назбирати ресурсів або пошукати місце для бази."
                };
                serverPlayer.sendSystemMessage(Component.literal("Chatty: "
                        + suggestions[this.getRandom().nextInt(suggestions.length)]));
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerUUID != null) tag.putUUID("OwnerUUID", ownerUUID);
        tag.putBoolean("Staying", staying);
        tag.putString("LastObservedChat", lastObservedChat);

        ListTag history = new ListTag();
        for (String entry : conversationMemory) history.add(StringTag.valueOf(entry));
        tag.put("ChatHistory", history);

        ListTag heard = new ListTag();
        for (String entry : heardMessages) heard.add(StringTag.valueOf(entry));
        tag.put("HeardChatHistory", heard);
        ListTag backpackTag = new ListTag();
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            if (!stack.isEmpty()) {
                CompoundTag itemTag = new CompoundTag();
                itemTag.putByte("Slot", (byte) i);
                stack.save(itemTag);
                backpackTag.add(itemTag);
            }
        }
        tag.put("ChattyBackpack", backpackTag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("OwnerUUID")) ownerUUID = tag.getUUID("OwnerUUID");
        staying = tag.getBoolean("Staying");
        lastObservedChat = tag.getString("LastObservedChat");

        conversationMemory.clear();
        ListTag history = tag.getList("ChatHistory", 8);
        for (int i = Math.max(0, history.size() - 12); i < history.size(); i++) {
            conversationMemory.addLast(history.getString(i));
        }

        heardMessages.clear();
        ListTag heard = tag.getList("HeardChatHistory", 8);
        for (int i = Math.max(0, heard.size() - 12); i < heard.size(); i++) {
            heardMessages.addLast(heard.getString(i));
        }
        for (int i = 0; i < backpack.getContainerSize(); i++) backpack.setItem(i, ItemStack.EMPTY);
        ListTag backpackTag = tag.getList("ChattyBackpack", 10);
        for (int i = 0; i < backpackTag.size(); i++) {
            CompoundTag itemTag = backpackTag.getCompound(i);
            int slot = itemTag.getByte("Slot") & 255;
            if (slot >= 0 && slot < backpack.getContainerSize()) {
                backpack.setItem(slot, ItemStack.of(itemTag));
            }
        }
        backpack.setChanged();
        memoryLoaded = false;
    }

    private static class FollowOwnerGoal extends Goal {
        private final CompanionEntity companion;
        private final double speed;
        private final float startDistance;
        private final float stopDistance;
        private Player owner;

        FollowOwnerGoal(CompanionEntity companion, double speed, float startDistance, float stopDistance) {
            this.companion = companion;
            this.speed = speed;
            this.startDistance = startDistance;
            this.stopDistance = stopDistance;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (companion.ownerUUID == null || companion.staying || companion.exploring) return false;
            Player candidate = companion.level().getPlayerByUUID(companion.ownerUUID);
            if (candidate == null || candidate.isSpectator() || !candidate.isAlive()) return false;
            if (companion.distanceToSqr(candidate) < startDistance * startDistance) return false;
            owner = candidate;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return owner != null && owner.isAlive() && !companion.staying && !companion.exploring
                    && companion.distanceToSqr(owner) > stopDistance * stopDistance;
        }

        @Override
        public void tick() {
            if (owner != null) {
                companion.getLookControl().setLookAt(owner, 10.0F, companion.getMaxHeadXRot());
                companion.getNavigation().moveTo(owner, speed);
            }
        }

        @Override
        public void stop() {
            owner = null;
            companion.getNavigation().stop();
        }
    }
}
