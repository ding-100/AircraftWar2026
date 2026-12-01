package edu.hitsz.aircraftwar.game;

/** A one-frame notice to draw a timed effect in playfield coordinates. */
public record CombatEffect(Kind kind, int x, int y, int sourceWidth) {
    public enum Kind {
        HIT, EXPLOSION, BOMB_WAVE
    }
}
