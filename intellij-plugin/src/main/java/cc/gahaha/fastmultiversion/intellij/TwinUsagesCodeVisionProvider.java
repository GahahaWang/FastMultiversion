package cc.gahaha.fastmultiversion.intellij;

import com.intellij.codeInsight.codeVision.CodeVisionRelativeOrdering;
import com.intellij.codeInsight.hints.codeVision.ReferencesCodeVisionProvider;
import com.intellij.java.JavaBundle;
import com.intellij.openapi.options.advanced.AdvancedSettings;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiMember;
import com.intellij.psi.PsiTypeParameter;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * "N usages" above a {@link Twins twin}, counted per version ({@link TwinUsages}), where the IDE's own count would
 * be wrong: the IDE leaves those twins to this provider, as it does other implicitly used declarations. Clicking it
 * shows the usages that {@link TwinFindUsagesHandlerFactory} finds.
 */
public final class TwinUsagesCodeVisionProvider extends ReferencesCodeVisionProvider {
    /** The IDE's own setting: the fewest usages that its Java hints show. */
    private static final String MINIMAL_USAGES = "code.vision.java.minimal.usages";

    @Override
    public boolean acceptsFile(PsiFile file) {
        return file instanceof PsiJavaFile && MultiversionProject.getInstance(file.getProject()).state() != null;
    }

    @Override
    public boolean acceptsElement(PsiElement element) {
        return element instanceof PsiMember && !(element instanceof PsiTypeParameter);
    }

    @Override
    public @Nullable String getHint(PsiElement element, PsiFile file) {
        TwinUsages.Usages usages = TwinUsages.of(element);
        if (usages == null || !usages.replaceTheIdes()) {
            return null;
        }
        int count = usages.references().size();
        return count < AdvancedSettings.getInt(MINIMAL_USAGES) ? null : JavaBundle.message("usages.telescope", count);
    }

    @Override
    public String getId() {
        return "fastmultiversion.twin.references";
    }

    @Override
    public List<CodeVisionRelativeOrdering> getRelativeOrderings() {
        return List.of(new CodeVisionRelativeOrdering.CodeVisionRelativeOrderingBefore("java.inheritors"));
    }
}
