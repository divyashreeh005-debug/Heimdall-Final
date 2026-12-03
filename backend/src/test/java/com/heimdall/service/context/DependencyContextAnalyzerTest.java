package com.heimdall.service.context;

import static org.assertj.core.api.Assertions.assertThat;

import com.heimdall.service.verification.LineRangeHelper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DependencyContextAnalyzerTest {

    private final DependencyContextAnalyzer analyzer = new DependencyContextAnalyzer();
    private final PatchParser patchParser = new PatchParser();

    @Test
    void resolvesOutboundCalleesAcrossPythonTsAndJavaImports() {
        List<String> treePaths = List.of(
                "backend/src/main/java/com/acme/service/BillingService.java",
                "backend/src/main/java/com/acme/web/OrderController.java",
                "frontend/src/api/client.ts",
                "frontend/src/pages/OrderPage.tsx",
                "scripts/services/tax.py",
                "scripts/app.py"
        );

        Map<String, String> changed = Map.of(
                "backend/src/main/java/com/acme/web/OrderController.java",
                "package com.acme.web;\nimport com.acme.service.BillingService;\nclass OrderController {}",
                "frontend/src/pages/OrderPage.tsx",
                "import { postOrder } from '../api/client';\nexport function OrderPage() {}",
                "scripts/app.py",
                "from services.tax import calculate_tax\nprint(calculate_tax(10))"
        );

        Set<String> callees = analyzer.resolveExactCalleePaths(changed, treePaths);

        assertThat(callees).containsExactlyInAnyOrder(
                "backend/src/main/java/com/acme/service/BillingService.java",
                "frontend/src/api/client.ts",
                "scripts/services/tax.py"
        );
    }

    @Test
    void extractsChangedSymbolsAndTargetsLargeCallerFilesPastLine500() {
        List<GitHubPullRequestFile> prFiles = List.of(
                new GitHubPullRequestFile(
                        "s1",
                        "utils.py",
                        null,
                        "modified",
                        2,
                        1,
                        3,
                        "@@ -1,2 +1,2 @@\n-def compute_discount(amount, rate):\n+def compute_discount(amount):\n",
                        null,
                        null
                )
        );
        Set<String> symbols = analyzer.extractChangedSymbols(prFiles, Map.of("utils.py", "def compute_discount(amount):\n    return amount * 0.9\n"));
        assertThat(symbols).contains("compute_discount");

        StringBuilder largeFile = new StringBuilder();
        largeFile.append("from utils import compute_discount\n");
        for (int i = 2; i <= 700; i++) {
            if (i == 650) {
                largeFile.append("result = compute_discount(total, 0.2)\n");
            } else {
                largeFile.append("# padding line ").append(i).append("\n");
            }
        }

        var focused = analyzer.buildFocusedSource(
                largeFile.toString(),
                patchParser,
                analyzer.buildImportPatterns(Set.of("utils")),
                analyzer.buildSymbolPatterns(symbols)
        );

        assertThat(focused.truncated()).isTrue();
        assertThat(focused.content()).contains("from utils import compute_discount");
        assertThat(focused.content()).contains("650 | result = compute_discount(total, 0.2)");
        assertThat(LineRangeHelper.isWithinAny(LineRangeHelper.parseRanges(focused.retrievedLineRanges()), 650, 650)).isTrue();
    }

    @Test
    void filtersBuildAndVendorPaths() {
        assertThat(analyzer.isIgnoredRepoPath("node_modules/pkg/index.js")).isTrue();
        assertThat(analyzer.isIgnoredRepoPath("backend/target/classes/App.class")).isTrue();
        assertThat(analyzer.isIgnoredRepoPath("frontend/dist/assets/index.js")).isTrue();
        assertThat(analyzer.isIgnoredRepoPath(".venv/lib/python3.11/site.py")).isTrue();
        assertThat(analyzer.isIgnoredRepoPath("backend/src/main/java/com/acme/App.java")).isFalse();
    }
}
