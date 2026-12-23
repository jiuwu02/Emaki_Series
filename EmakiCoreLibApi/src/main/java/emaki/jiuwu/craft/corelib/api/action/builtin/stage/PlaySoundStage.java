package emaki.jiuwu.craft.corelib.api.action.builtin.stage;

import java.util.Map;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.builtin.BaseStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.StageSupport;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionDomain;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameter;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameterType;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.gui.SoundParser;

public final class PlaySoundStage extends BaseStage {

    public PlaySoundStage() {
        super("play_sound", "feedback", "向目标播放音效.",
                CoreTargetRequirement.REQUIRED_ENTITY, CoreActionExecutionDomain.CONTEXT_ENTITY,
                CoreStageParameter.required("sound", CoreStageParameterType.SOUND, "音效键"),
                CoreStageParameter.optional("volume", CoreStageParameterType.DOUBLE, "1", "音量"),
                CoreStageParameter.optional("pitch", CoreStageParameterType.DOUBLE, "1", "音高"));
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        Player target = StageSupport.player(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_player");
        }
        String key = arguments.getString("sound");
        Sound sound = SoundParser.resolve(key);
        if (sound == null) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.play_sound.unknown_sound", Map.of("sound", key));
        }
        SoundParser.SoundDefinition definition = SoundParser.parse(Map.of(
                "sound", key,
                "volume", arguments.getString("volume", "1"),
                "pitch", arguments.getString("pitch", "1")));
        target.playSound(target.getLocation(), sound, definition.volume(), definition.pitch());
        return CoreActionOutcome.success();
    }
}
