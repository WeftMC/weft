package weft.entity;

import weft.Switch;

/**
 * The state of the wings, which only a client draws. The server computes it in every turn all the same. It approaches a value step
 * by step until rounding stops it there. An entity that has stood still for long enough skips the step then. In 1.21.4 there was
 * the state of the legs too: since 1.21.5 only a client computes it.
 */
public final class Animations {

    public static final Switch SWITCH = Switch.of("animations", true);

    private Animations() {
    }
}
