package emaki.jiuwu.craft.corelib.api.debug;

import java.util.logging.Level;
import java.util.logging.Logger;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import java.util.Map;

public class FailureRecorder {

    private static final Logger LOGGER = Logger.getLogger(FailureRecorder.class.getName());

    protected FailureRecorder() {
    }

    public static void recordIgnoredFailure(String module, String location, Throwable failure) {
        LogTags.send(LOGGER, null, Level.WARNING, "debug.ignored_failure", Map.of("module", module, "location", location), failure);
    }
}