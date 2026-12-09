package cc.gahaha.fastmultiversion.intellij;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.daemon.impl.HighlightVisitor;
import com.intellij.codeInsight.daemon.impl.analysis.HighlightInfoHolder;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiJavaFile;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The IDE's own Java error checks (types, flow, ...), run on elements of a file that is not in an editor, such as a view. */
final class JavaErrors {
    private static final String JAVA_HIGHLIGHT_VISITOR = "com.intellij.codeInsight.daemon.impl.analysis.HighlightVisitorImpl";

    private JavaErrors() {
    }

    /**
     * The errors that the IDE's Java checks find in {@code elements} of {@code file}, given children first, as the IDE
     * visits them; {@code null} without the Java plugin's highlighting visitor.
     */
    static @Nullable List<HighlightInfo> of(PsiJavaFile file, List<PsiElement> elements) {
        HighlightVisitor visitor = javaHighlightVisitor(file);
        if (visitor == null) {
            return null;
        }
        HighlightInfoHolder infos = new HighlightInfoHolder(file);
        visitor.analyze(file, false, infos, () -> elements.forEach(visitor::visit));
        List<HighlightInfo> errors = new ArrayList<>();
        for (int i = 0; i < infos.size(); i++) {
            HighlightInfo info = infos.get(i);
            if (info.getSeverity() == HighlightSeverity.ERROR && info.getDescription() != null) {
                errors.add(info);
            }
        }
        return errors;
    }

    /**
     * The Java plugin's highlighting visitor, which reports the Java errors. Found by the name of its class, which
     * is not part of the IDE's API: without it (if the Java plugin renamed it), the errors are not found.
     */
    private static @Nullable HighlightVisitor javaHighlightVisitor(PsiJavaFile file) {
        for (HighlightVisitor visitor : HighlightVisitor.EP_HIGHLIGHT_VISITOR.getExtensionList(file.getProject())) {
            if (isJavaHighlightVisitor(visitor.getClass()) && visitor.suitableForFile(file)) {
                return visitor.clone();
            }
        }
        return null;
    }

    private static boolean isJavaHighlightVisitor(@Nullable Class<?> type) {
        for (; type != null; type = type.getSuperclass()) {
            if (JAVA_HIGHLIGHT_VISITOR.equals(type.getName())) {
                return true;
            }
        }
        return false;
    }
}
