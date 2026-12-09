package cc.gahaha.fastmultiversion.intellij;

import com.intellij.find.findUsages.FindUsagesHandler;
import com.intellij.find.findUsages.FindUsagesHandlerFactory;
import com.intellij.find.findUsages.FindUsagesOptions;
import com.intellij.openapi.application.ReadAction;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.search.PsiSearchScopeUtil;
import com.intellij.usageView.UsageInfo;
import com.intellij.util.Processor;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Find Usages, and the usages shown from the "N usages" hint, of a {@link Twins twin}: the names that use it in a
 * version they run in ({@link TwinUsages}), not those that the IDE resolves to it.
 */
public final class TwinFindUsagesHandlerFactory extends FindUsagesHandlerFactory {
    @Override
    public boolean canFindUsages(PsiElement element) {
        return TwinUsages.isTwin(element);
    }

    @Override
    public @Nullable FindUsagesHandler createFindUsagesHandler(PsiElement element, boolean forHighlightUsages) {
        // Highlighting usages in the file starts from what the IDE resolves the name at the caret to: it stays the IDE's.
        return forHighlightUsages ? null : new Handler(element);
    }

    private static final class Handler extends FindUsagesHandler {
        Handler(PsiElement element) {
            super(element);
        }

        @Override
        public boolean processElementUsages(PsiElement element, Processor<? super UsageInfo> processor, FindUsagesOptions options) {
            List<UsageInfo> usages = ReadAction.computeBlocking(() -> {
                TwinUsages.Usages found = TwinUsages.of(element);
                return found == null ? null : found.references().stream()
                        .filter(reference -> PsiSearchScopeUtil.isInScope(options.searchScope, reference))
                        .map(reference -> new UsageInfo((PsiReference) reference)).toList();
            });
            if (usages == null) {
                return super.processElementUsages(element, processor, options);
            }
            for (UsageInfo usage : usages) {
                if (!processor.process(usage)) {
                    return false;
                }
            }
            return true;
        }
    }
}
