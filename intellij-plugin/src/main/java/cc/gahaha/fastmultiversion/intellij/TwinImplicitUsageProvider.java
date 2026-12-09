package cc.gahaha.fastmultiversion.intellij;

import com.intellij.codeInsight.daemon.ImplicitUsageProvider;
import com.intellij.psi.PsiElement;

/**
 * A {@link Twins twin} that a name uses in some version is used, though the IDE resolves that name to another twin;
 * and the IDE's count of its usages, which would be wrong, gives way to the {@link TwinUsagesCodeVisionProvider
 * plugin's}. A twin that no name uses is still reported as unused.
 */
public final class TwinImplicitUsageProvider implements ImplicitUsageProvider {
    @Override
    public boolean isImplicitUsage(PsiElement element) {
        TwinUsages.Usages usages = TwinUsages.of(element);
        return usages != null && usages.replaceTheIdes();
    }

    @Override
    public boolean isImplicitRead(PsiElement element) {
        return false;
    }

    @Override
    public boolean isImplicitWrite(PsiElement element) {
        return false;
    }
}
