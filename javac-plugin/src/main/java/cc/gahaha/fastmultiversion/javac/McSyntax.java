package cc.gahaha.fastmultiversion.javac;

import com.sun.tools.javac.tree.JCTree;
import com.sun.tools.javac.tree.JCTree.JCAnnotation;
import com.sun.tools.javac.tree.JCTree.JCCompilationUnit;
import com.sun.tools.javac.tree.JCTree.JCExpression;
import com.sun.tools.javac.tree.JCTree.JCFieldAccess;
import com.sun.tools.javac.tree.JCTree.JCIdent;
import com.sun.tools.javac.tree.JCTree.JCImport;
import com.sun.tools.javac.tree.JCTree.JCMethodInvocation;
import com.sun.tools.javac.tree.TreeInfo;
import com.sun.tools.javac.util.Name;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Recognizes {@code Mc}, {@code Mc.range} (and the deprecated {@code Mc.is}) and {@code @Mc.Is} in a parse tree.
 * Names are not resolved yet, so a simple name counts only if the file's imports (or its package) make it refer
 * to our class.
 */
final class McSyntax {
    static final String PACKAGE = "cc.gahaha.fastmultiversion";
    static final String MC = PACKAGE + ".Mc";
    /** The annotation {@code @Mc.Is}, nested in {@code Mc}. */
    static final String MC_IS = MC + ".Is";
    /** The names of the condition: {@code range}, and {@code is}, its deprecated former name. */
    static final List<String> CONDITIONS = List.of("range", "is");

    private final boolean mcBySimpleName;
    private final boolean isAnnotationBySimpleName;
    /** The names of {@link #CONDITIONS} that a static import makes refer to {@code Mc}'s. */
    private final Set<String> conditionsByStaticImport = new HashSet<>();

    McSyntax(JCCompilationUnit unit) {
        boolean mcImported = false;
        boolean otherMc = false;
        boolean isImported = false;
        boolean otherIs = false;
        boolean mcMembers = false;
        boolean wholePackage = unit.getPackageName() != null && unit.getPackageName().toString().equals(PACKAGE);
        boolean staticMembers = false;
        Set<String> ownStatic = new HashSet<>();
        Set<String> otherStatic = new HashSet<>();
        for (JCTree def : unit.defs) {
            if (!(def instanceof JCImport imp)) {
                continue;
            }
            String full = TreeInfo.fullName(imp.qualid).toString();
            String simple = imp.qualid.name.toString();
            // The annotation by its simple name: imported itself, or with Mc's members (static or not).
            mcMembers |= full.equals(MC + ".*");
            if (simple.equals("Is")) {
                isImported |= full.equals(MC_IS);
                otherIs |= !full.equals(MC_IS);
            }
            if (imp.isStatic()) {
                staticMembers |= full.equals(MC + ".*");
                (full.equals(MC + "." + simple) ? ownStatic : otherStatic).add(simple);
            } else if (full.equals(PACKAGE + ".*")) {
                wholePackage = true;
            } else if (simple.equals("Mc")) {
                mcImported |= full.equals(MC);
                otherMc |= !full.equals(MC);
            }
        }
        this.mcBySimpleName = mcImported || (wholePackage && !otherMc);
        this.isAnnotationBySimpleName = isImported || (mcMembers && !otherIs);
        // As for classes, a single static import of another member with the name wins over Mc's imported on demand.
        for (String name : CONDITIONS) {
            if (ownStatic.contains(name) || (staticMembers && !otherStatic.contains(name))) {
                conditionsByStaticImport.add(name);
            }
        }
    }

    /** Whether {@code expr} names the class {@code Mc}. */
    boolean isMc(JCExpression expr) {
        return names(expr, "Mc", mcBySimpleName, MC);
    }

    /**
     * Whether {@code call} is {@code Mc.range(x)} or {@code Mc.is(x)}, or {@code range(x)} or {@code is(x)} through a
     * static import.
     *
     * @param shadowed whether an enclosing class declares its own method of the name, which hides the import
     */
    boolean isCondition(JCMethodInvocation call, Predicate<String> shadowed) {
        if (call.args.size() != 1) {
            return false;
        }
        if (call.meth instanceof JCFieldAccess select) {
            return isConditionName(select.name) && isMc(select.selected);
        }
        if (call.meth instanceof JCIdent ident && isConditionName(ident.name)) {
            String name = ident.name.toString();
            return conditionsByStaticImport.contains(name) && !shadowed.test(name);
        }
        return false;
    }

    /** Whether {@code name} is {@code range} or {@code is}. */
    static boolean isConditionName(Name name) {
        return CONDITIONS.stream().anyMatch(name::contentEquals);
    }

    /** Whether {@code annotation} is {@code @Mc.Is}, or {@code @Is} through an import of it. */
    boolean isMcIsAnnotation(JCAnnotation annotation) {
        JCTree type = annotation.annotationType;
        if (type instanceof JCFieldAccess select) {
            return select.name.contentEquals("Is") && isMc(select.selected);
        }
        return type instanceof JCIdent ident && ident.name.contentEquals("Is") && isAnnotationBySimpleName;
    }

    private static boolean names(JCExpression expr, String simple, boolean bySimpleName, String qualified) {
        if (expr instanceof JCIdent ident) {
            return bySimpleName && ident.name.contentEquals(simple);
        }
        if (expr instanceof JCFieldAccess) {
            Name full = TreeInfo.fullName(expr);
            return full != null && full.contentEquals(qualified);
        }
        return false;
    }
}
