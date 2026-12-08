package io.flagship.server.service;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.Patch;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/** FR7: unified diff between two versions, computed on pretty-printed JSON. */
@Service
public class DiffService {
    public String diff(String beforeJson, String afterJson) {
        List<String> before = lines(Json.pretty(beforeJson));
        List<String> after = lines(Json.pretty(afterJson));
        Patch<String> patch = DiffUtils.diff(before, after);
        if (patch.getDeltas().isEmpty()) {
            return "";
        }
        return String.join("\n", UnifiedDiffUtils.generateUnifiedDiff("before", "after", before, patch, 3));
    }

    private static List<String> lines(String s) {
        return s.isEmpty() ? List.of() : Arrays.asList(s.split("\n"));
    }
}
