package edu.hitsz.aircraftwar.game;

import edu.hitsz.aircraftwar.game.aircraft.BossEnemy;
import edu.hitsz.aircraftwar.game.aircraft.EnemyPro;
import edu.hitsz.aircraftwar.game.aircraft.MobEnemy;
import edu.hitsz.aircraftwar.game.bullet.HeroBullet;

import org.junit.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class GameSessionTest {
    @Test
    public void heroStaysWithinThePlayfield() {
        GameSession session = centeredMobs();
        session.moveHero(-100, 1000);

        assertEquals(Sprite.HERO.width / 2, session.getHero().getLocationX());
        assertEquals(AbstractFlyingObject.FIELD_HEIGHT - Sprite.HERO.height / 2,
                session.getHero().getLocationY());
    }

    @Test
    public void oneBulletDestroysOneMobAndAddsTenPoints() {
        GameSession session = centeredMobs();
        EnumSet<GameEvent> events = EnumSet.noneOf(GameEvent.class);
        for (int tick = 0; tick < 120 && session.getScore() == 0; tick++) {
            events = session.update();
        }

        assertTrue(events.contains(GameEvent.BULLET_HIT));
        assertEquals(10, session.getScore());
        assertEquals(100, session.getHero().getHp());
        assertEquals(List.of(CombatEffect.Kind.EXPLOSION), effectKinds(session));

        session.update();
        assertTrue(session.getFrameEffects().isEmpty());
    }

    @Test
    public void nonFatalHitEmitsASparkWithoutAnExplosion() {
        GameSession session = centeredEnemies(2, 2);
        for (int tick = 0; tick < 120; tick++) {
            if (session.update().contains(GameEvent.BULLET_HIT) && !session.getFrameEffects().isEmpty()) {
                assertEquals(List.of(CombatEffect.Kind.HIT), effectKinds(session));
                assertEquals(0, session.getScore());
                return;
            }
        }
        throw new AssertionError("No non-fatal hit occurred");
    }

    @Test
    public void bombEmitsWaveAndExplosionOnlyForDestroyedEnemies() {
        GameSession session = collectFirstSupply(1, 4, Sprite.BOMB, GameEvent.BOMB_EXPLODED);

        assertEquals(List.of(CombatEffect.Kind.BOMB_WAVE, CombatEffect.Kind.EXPLOSION),
                effectKinds(session));
        assertEquals(20, session.getScore());
        assertTrue(session.getEnemies().isEmpty());
        assertTrue(session.getEnemyBullets().isEmpty());
    }

    @Test
    public void bombDamageToSurvivingEnemyOnlyEmitsHitEffect() {
        GameSession session = collectFirstSupply(3, 4, Sprite.BOMB, GameEvent.BOMB_EXPLODED);

        assertEquals(List.of(CombatEffect.Kind.BOMB_WAVE, CombatEffect.Kind.HIT),
                effectKinds(session));
        assertEquals(20, session.getScore());
        assertEquals(1, session.getEnemies().size());
    }

    @Test
    public void freezePickupMarksAnEliteUntilItsOriginalTimerEnds() {
        GameSession session = collectFirstSupply(1, 3, Sprite.FREEZE, GameEvent.SUPPLY_COLLECTED);
        AbstractFlyingObject elite = session.getEnemies().get(0);

        assertTrue(elite.hasColdEffect());
        assertTrue(elite.isFrozen());
        assertEquals(0, elite.getSpeedY());
        for (int tick = 0; tick < 99; tick++) {
            elite.forward();
        }
        assertTrue(elite.isFrozen());

        elite.forward();

        assertFalse(elite.hasColdEffect());
        assertFalse(elite.isFrozen());
        assertEquals(8, elite.getSpeedY());
    }

    @Test
    public void frozenMobKeepsTheEffectWithoutATimer() {
        MobEnemy mob = new MobEnemy(256, 100, 6, 30);
        mob.onFreeze();
        for (int tick = 0; tick < 150; tick++) {
            mob.forward();
        }

        assertTrue(mob.hasColdEffect());
        assertTrue(mob.isFrozen());
        assertEquals(100, mob.getLocationY());
    }

    @Test
    public void slowedEnemyHasColdEffectAndKeepsMoving() {
        EnemyPro enemy = new EnemyPro(256, 100, 2, 10, 60);
        enemy.onFreeze();
        enemy.forward();

        assertTrue(enemy.hasColdEffect());
        assertFalse(enemy.isFrozen());
        assertEquals(105, enemy.getLocationY());
    }

    @Test
    public void bossRemainsImmuneToColdEffects() {
        BossEnemy boss = new BossEnemy(256, 100, 5, 300);
        boss.onFreeze();

        assertFalse(boss.hasColdEffect());
        assertEquals(5, boss.getSpeedX());
    }

    @Test
    public void bodyCollisionEndsTheRoundWithoutAProjectile() {
        GameSession session = centeredMobs();
        for (int tick = 0; tick < 50; tick++) {
            session.update();
        }
        session.moveHero(256, 60);
        int gameOverEvents = 0;
        for (int tick = 50; tick < 59; tick++) {
            if (session.update().contains(GameEvent.GAME_OVER)) {
                gameOverEvents++;
            }
        }

        assertEquals(1, gameOverEvents);
        assertTrue(session.isGameOver());
        assertEquals(0, session.getScore());
    }

    @Test
    public void enemyAndBulletOutsideOfThePlayfieldAreRemoved() {
        MobEnemy enemy = new MobEnemy(256, 767, 6, 30);
        HeroBullet bullet = new HeroBullet(256, 1, 0, -5, 50);

        enemy.forward();
        bullet.forward();

        assertTrue(enemy.notValid());
        assertTrue(bullet.notValid());
    }

    @Test
    public void collisionUsesTheAircraftInnerHeight() {
        MobEnemy enemy = new MobEnemy(100, 100, 6, 30);

        assertTrue(enemy.crash(new HeroBullet(100, 124, 0, -5, 50)));
        assertFalse(enemy.crash(new HeroBullet(100, 125, 0, -5, 50)));
    }

    @Test
    public void newRoundHasIndependentHeroAndHardModeStartsWithShield() {
        GameSession first = centeredMobs();
        first.getHero().decreaseHp(100);

        GameSession second = new GameSession(Difficulty.HARD);
        assertEquals(100, second.getHero().getHp());
        assertTrue(second.isShieldActive());

        for (int tick = 0; tick < 125; tick++) {
            second.update();
        }
        assertFalse(second.isShieldActive());
    }

    @Test
    public void normalModeReportsBossArrivalAfterThreeHundredPoints() {
        GameSession session = centeredMobs(Difficulty.NORMAL);
        int bossArrivals = 0;
        for (int tick = 0; tick < 2400 && !session.isGameOver(); tick++) {
            if (session.update().contains(GameEvent.BOSS_ENTERED)) {
                bossArrivals++;
                assertTrue(session.getScore() >= 300);
                break;
            }
        }
        assertEquals(1, bossArrivals);
    }

    private GameSession collectFirstSupply(int followingEnemyKind, int supplyKind,
                                           Sprite expectedSprite, GameEvent expectedEvent) {
        GameSession session = centeredEnemies(1, followingEnemyKind, supplyKind);
        for (int tick = 0; tick < 150; tick++) {
            if (!session.getSupplies().isEmpty() && !session.getEnemies().isEmpty()) {
                break;
            }
            session.update();
        }
        assertEquals(1, session.getSupplies().size());
        assertEquals(1, session.getEnemies().size());

        AbstractFlyingObject supply = session.getSupplies().get(0);
        assertEquals(expectedSprite, supply.getSprite());
        session.moveHero(supply.getLocationX(), supply.getLocationY());
        assertTrue(session.update().contains(expectedEvent));
        return session;
    }

    private List<CombatEffect.Kind> effectKinds(GameSession session) {
        return session.getFrameEffects().stream().map(CombatEffect::kind).toList();
    }

    private GameSession centeredEnemies(int firstKind, int followingKind) {
        return centeredEnemies(firstKind, followingKind, 4);
    }

    private GameSession centeredEnemies(int firstKind, int followingKind, int supplyKind) {
        return new GameSession(Difficulty.EASY, new Random() {
            private boolean spawnedFirst;

            @Override
            public int nextInt(int bound) {
                if (bound == 4) {
                    int kind = spawnedFirst ? followingKind : firstKind;
                    spawnedFirst = true;
                    return kind;
                }
                return switch (bound) {
                    case 39 -> 0;
                    case 5 -> supplyKind;
                    default -> bound / 2;
                };
            }
        });
    }

    private GameSession centeredMobs() {
        return centeredMobs(Difficulty.EASY);
    }

    private GameSession centeredMobs(Difficulty difficulty) {
        return new GameSession(difficulty, new Random() {
            @Override
            public int nextInt(int bound) {
                return bound == 4 || bound == 39 ? 0 : bound / 2;
            }
        });
    }
}
