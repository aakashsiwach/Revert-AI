package ai.revert.core.model;

/** Recovery semantics; compensation is not equivalent to exact rollback. */
public enum Reversibility {
    REVERSIBLE, COMPENSATABLE, IRREVERSIBLE, UNKNOWN
}
