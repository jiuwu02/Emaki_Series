package emaki.jiuwu.craft.skills.model;

public record SkillSlotBinding(int slotIndex,
        String skillId,
        String triggerId,
        int slot) {

    public SkillSlotBinding(int slotIndex, String skillId, String triggerId) {
        this(slotIndex, skillId, triggerId, 0);
    }

    public SkillSlotBinding {
        slotIndex = Math.max(0, slotIndex);
        slot = Math.max(0, slot);
    }

    public boolean isEmpty() {
        return skillId == null || skillId.isBlank();
    }
}
