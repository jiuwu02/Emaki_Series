package emaki.jiuwu.craft.corelib.api.diagnostics;

import java.util.Map;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 诊断语言键的插件侧贡献接口.
 *
 * <p>EmakiCoreLib 只维护自己产出的诊断文案; 其它插件产出的诊断键 (动作源段/动作段等的失败原因,
 * 如 {@code action.source.team_members.no_caster}) 由各插件在自己的 lang 资源中维护,
 * 并通过 {@code EmakiCoreLibApi.registerDiagnosticMessages(Plugin, CoreDiagnosticMessages)}
 * 注册本接口提供解析. 这样诊断文案的分工与模块边界一致, CoreLib 只提供解析框架.
 *
 * <p>解析顺序: 渲染方本插件 lang 优先, 未命中时按注册顺序询问各贡献方, 首个非空结果生效.
 * 未命中任何贡献方时渲染方回退到 {@code action.diagnostic.unknown_reason} 兜底文案.
 */
public interface CoreDiagnosticMessages {

    /**
     * 解析一个诊断语言键.
     *
     * <p>实现方应只查自己模块的 lang 资源并返回已本地化的文案模板;
     * 未持有该键时返回 {@code null} 或空白, 由下一个贡献方继续解析.
     * 请勿在此方法内再次调用消息渲染管线的全局兜底, 否则会触发重入保护而跳过.
     *
     * @param key          诊断键, 如 {@code action.source.team_members.no_caster}
     * @param replacements 占位符替换表, 可为 {@code null}
     * @return 已本地化的文案模板; 未命中时返回 {@code null} 或空白
     */
    @Nullable
    String resolve(@NotNull String key, @Nullable Map<String, ?> replacements);
}
