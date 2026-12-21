package com.ornnplanner.arena;

/** What the automatic brain picked for a fighter (moved out of {@code AutoBrain} for the fight core, Rodada 36). */
/** The brain the automatic picked for a slot, and why. */
public class BrainChoice {
    public int fighter;
    /** cenario | parecido | geral | classe | tatico */
    public String kind;
    /** ai:&lt;id&gt; or tactical: what fixing it puts in the slot. */
    public String brain;
    public Long policyId;
    public Integer version;
    /** The champion, or the class of a class AI. */
    public String owner;
    /** What the row behind the choice says (null = no result of it yet). */
    public Boolean won;
    public Boolean clean;
    public Boolean died;
    public Double time;
    /**
     * Rodada 30: "equipe" when the fight has enough champions of each side near this one (the team-fight AIs were
     * looked at first), "rota" otherwise.
     */
    public String fight;
    /** Rodada 30: the team fight found no AI of its own and went on with the lane ones. */
    public Boolean teamFallback;
}
