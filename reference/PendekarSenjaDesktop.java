import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferStrategy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.swing.JFrame;

/** Pendekar Senja - game bela diri 3D tanpa library tambahan. JDK 17+. */
public class PendekarSenja extends Canvas {
    record Move(double wind, double act, double rec, int dmg, int post, double reach, int limb, boolean low, boolean knock) {}
    record Item(double depth, Color color, double width, double[] a, double[] b) {}
    // limb: 0 tangan kanan, 1 tangan kiri, 2 tendangan, 3 sapuan
    static final Move JAB = new Move(.09, .07, .16, 5, 9, 1.8, 1, false, false),
            CROSS = new Move(.11, .07, .18, 7, 11, 1.8, 0, false, false),
            HOOK = new Move(.13, .08, .2, 8, 13, 1.8, 1, false, false),
            KICK = new Move(.2, .1, .26, 12, 20, 2.2, 2, false, false),
            SWEEP = new Move(.22, .1, .32, 10, 22, 2.2, 3, true, true),
            SMASH = new Move(.26, .1, .34, 18, 30, 2.3, 2, false, true),
            E_PUNCH = new Move(.42, .08, .3, 8, 16, 1.8, 0, false, false),
            E_KICK = new Move(.55, .1, .4, 13, 24, 2.2, 2, false, false),
            E_SWEEP = new Move(.65, .1, .45, 11, 20, 2.2, 3, true, true);
    static final double PITCH = .32, CY = 3.6, NEAR = .3;

    enum S { FREE, ATTACK, DODGE, DUCK, HOP, HIT, BROKEN, DOWN, FINISH, DEAD }

    static class Fighter {
        double x, z, vx, vz, face, hp, max, post, t, cool, guardT, parryT = 9, calm, walk, aim, strafe, dx, dz, twist;
        S state = S.FREE;
        Move move;
        boolean hit, guard, boss;
        final Color color;
        final double[][] pose = base();
        Fighter(double x, double z, double hp, Color c) { this.x = x; this.z = z; this.hp = max = hp; color = c; }
        void set(S s) { state = s; t = 0; }
        void attack(Move m) { move = m; hit = false; guard = false; set(S.ATTACK); }
        boolean alive() { return state != S.DEAD; }
    }

    final boolean[] down = new boolean[600];
    final ConcurrentLinkedQueue<Integer> presses = new ConcurrentLinkedQueue<>();
    final List<Fighter> foes = new ArrayList<>();
    Fighter me, token;
    double camYaw, camX, camZ, ix, iz, stop, shake, focus, buffT, comboT, spawnT, msgT;
    double fx, fz, yawV, clock;
    Fighter lock;
    int wave, combo;
    boolean heavy;
    String msg = "";

    PendekarSenja() {
        setPreferredSize(new Dimension(1100, 680));
        addKeyListener(new KeyAdapter() {
            public void keyPressed(KeyEvent e) { key(e.getKeyCode(), true); }
            public void keyReleased(KeyEvent e) { key(e.getKeyCode(), false); }
        });
        addMouseListener(new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                requestFocus();
                presses.add(e.getButton() == MouseEvent.BUTTON1 ? (int) 'J' : (int) 'K');
            }
        });
        addFocusListener(new FocusAdapter() {
            public void focusLost(FocusEvent e) { Arrays.fill(down, false); }
        });
        reset();
    }

    void key(int k, boolean on) {
        if (k >= down.length) return;
        if (on && !down[k]) presses.add(k);
        down[k] = on;
    }

    void reset() {
        me = new Fighter(0, -4, 100, new Color(35, 150, 185));
        foes.clear();
        token = null;
        wave = combo = 0;
        focus = camYaw = camX = buffT = stop = 0;
        camZ = -10.5;
        fx = me.x;
        fz = me.z;
        yawV = 0;
        lock = null;
        spawnT = 1;
    }

    void spawn() {
        wave++;
        int n = wave == 3 ? 2 : wave + 1;
        for (int i = 0; i < n; i++) {
            boolean b = wave == 3 && i == 0;
            Fighter f = new Fighter(-5 + i * 5, 9, b ? 180 : 60, b ? new Color(130, 45, 160) : new Color(180, 60, 45));
            f.boss = b;
            f.face = f.aim = Math.PI;
            f.strafe = i % 2 == 0 ? 1 : -1;
            f.cool = 1 + i;
            foes.add(f);
        }
        say(wave == 3 ? "GURU BESAR!" : "GELOMBANG " + wave);
    }

    // ---------- logika ----------
    void say(String s) { msg = s; msgT = 1.3; }
    static double dist(Fighter a, Fighter b) { return Math.hypot(a.x - b.x, a.z - b.z); }
    static double angle(Fighter a, Fighter b) { return Math.atan2(b.x - a.x, b.z - a.z); }
    static double turn(double a, double b, double k) { return a + Math.IEEEremainder(b - a, Math.PI * 2) * k; }
    static double ease(double rate, double dt) { return 1 - Math.exp(-rate * dt); }
    static double clamp(double v, double m) { return Math.max(-m, Math.min(m, v)); }
    boolean ready() { return me.state == S.FREE || me.state == S.ATTACK && me.t > me.move.wind + me.move.act + .03; }

    Fighter target() { // target "lengket" supaya badan dan kamera tidak bergetar
        Fighter best = null;
        double bd = 10;
        for (Fighter f : foes) {
            double d = dist(me, f) - (f == lock ? 1.2 : 0);
            if (f.alive() && d < bd) { bd = d; best = f; }
        }
        return lock = best;
    }

    void update(double dt) {
        clock += dt;
        msgT -= dt;
        shake *= Math.exp(-10 * dt);
        if (stop > 0) { stop -= dt; dt *= .2; } // slow-motion singkat, bukan freeze
        double fw = (down['W'] ? 1 : 0) - (down['S'] ? 1 : 0), rt = (down['D'] ? 1 : 0) - (down['A'] ? 1 : 0);
        double s = Math.sin(camYaw), c = Math.cos(camYaw);
        ix = s * fw + c * rt;
        iz = c * fw - s * rt;
        double len = Math.hypot(ix, iz);
        if (len > 0) { ix /= len; iz /= len; }
        for (Integer k; (k = presses.poll()) != null; ) press(k, target());

        Fighter tg = target();
        me.guard = down[KeyEvent.VK_SHIFT] && me.state == S.FREE;
        if (me.state == S.FREE) {
            double sp = me.guard ? 1.8 : 5.5, k = ease(len > 0 ? 10 : 13, dt);
            me.vx += (ix * sp - me.vx) * k;
            me.vz += (iz * sp - me.vz) * k;
            if (tg != null && dist(me, tg) < 4) me.aim = angle(me, tg);
            else if (len > 0) me.aim = Math.atan2(ix, iz);
        }
        buffT -= dt;
        comboT -= dt;
        if (comboT <= 0) combo = 0;
        if (buffT > 0 && ready()) {
            Move m;
            if (heavy) { m = combo >= 3 ? SMASH : combo == 2 ? SWEEP : KICK; combo = 0; }
            else m = new Move[]{JAB, CROSS, HOOK, KICK}[combo++ % 4];
            if (tg != null && dist(me, tg) < 4.5) me.aim = angle(me, tg);
            me.attack(m);
            buffT = 0;
            comboT = 1;
            for (Fighter e : foes)
                if (e.state == S.FREE && dist(me, e) < 3 && Math.random() < (e.boss ? .5 : .22)) e.guardT = .6;
        }
        for (Fighter e : foes) think(e, dt);
        step(me, tg, dt);
        for (Fighter e : foes) step(e, me, dt);

        List<Fighter> all = new ArrayList<>(foes);
        all.add(me);
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++) {
                Fighter a = all.get(i), b = all.get(j);
                double d = dist(a, b);
                if (!a.alive() || !b.alive() || d >= .9 || d == 0) continue;
                double push = (.9 - d) / d / 2 * Math.min(1, dt * 14);
                double px = (b.x - a.x) * push, pz = (b.z - a.z) * push;
                a.x -= px; a.z -= pz; b.x += px; b.z += pz;
            }
        if (wave < 3 && foes.stream().noneMatch(Fighter::alive)) {
            spawnT -= dt;
            if (spawnT <= 0) { foes.clear(); spawn(); spawnT = 2; }
        }
        // kamera: fokus dan kecepatan putar diredam
        fx += (me.x - fx) * ease(10, dt);
        fz += (me.z - fz) * ease(10, dt);
        double goal = ((down['E'] ? 1 : 0) - (down['Q'] ? 1 : 0)) * 2.4;
        if (tg != null && dist(me, tg) < 7) {
            double diff = Math.IEEEremainder(angle(me, tg) - camYaw, Math.PI * 2);
            goal += Math.signum(diff) * Math.max(0, Math.abs(diff) - .35) * 1.8;
        }
        yawV += (goal - yawV) * ease(7, dt);
        camYaw += yawV * dt;
        camX = clamp(fx - Math.sin(camYaw) * 6.5, 13.6);
        camZ = clamp(fz - Math.cos(camYaw) * 6.5, 13.6);
    }

    void press(int k, Fighter tg) {
        if (k == 'R') { reset(); return; }
        if (!me.alive()) return;
        if (k == KeyEvent.VK_SHIFT && me.parryT > .45) me.parryT = 0; // anti spam parry
        if (k == 'J' || k == 'K') { heavy = k == 'K'; buffT = .3; }
        if (!ready()) return;
        boolean shift = down[KeyEvent.VK_SHIFT];
        if (shift && k == 'S') { me.guard = false; me.set(S.DUCK); }
        else if (shift && k == 'W') { me.guard = false; me.set(S.HOP); }
        else if (k == ' ') {
            boolean moving = ix != 0 || iz != 0;
            me.dx = moving ? ix : -Math.sin(me.face);
            me.dz = moving ? iz : -Math.cos(me.face);
            me.guard = false;
            me.set(S.DODGE);
        } else if (k == 'F' && tg != null && dist(me, tg) < 3) {
            if (tg.state == S.BROKEN) {
                me.aim = angle(me, tg);
                me.set(S.FINISH);
                stop = .18;
                shake = .25;
                if (tg.boss && tg.hp > 70) { tg.hp -= 70; tg.post = 0; tg.set(S.DOWN); }
                else { tg.hp = 0; tg.set(S.DEAD); }
                me.hp = Math.min(100, me.hp + 15);
                say("TAKEDOWN!");
            } else if (focus >= 100) {
                focus = 0;
                tg.post = 100;
                check(tg);
            }
        }
    }

    void think(Fighter e, double dt) {
        e.cool -= dt;
        if (token != null && (!token.alive() || token.state != S.ATTACK && token.cool > 0)) token = null;
        e.guard = e.state == S.FREE && e.guardT > 0;
        if (e.state != S.FREE) return;
        double d = dist(e, me), fwd, side = 0;
        e.aim = angle(e, me);
        if (token == null && e.cool <= 0 && me.alive() && me.state != S.DOWN) token = e;
        if (token == e) {
            fwd = Math.min(3.8, (d - 1.2) * 4);
            if (d < 1.85 && Math.cos(e.aim - e.face) > .8) {
                double r = Math.random();
                e.attack(r < .2 ? E_SWEEP : r < .45 ? E_KICK : E_PUNCH);
                e.cool = e.boss ? .2 + Math.random() * .7 : .9 + Math.random() * 1.6;
                return;
            }
        } else { // mengelilingi sambil menunggu giliran
            fwd = clamp((d - 3.5) * 1.6, 2.6);
            side = e.strafe * 1.3;
        }
        double s = Math.sin(e.face), c = Math.cos(e.face), k = ease(6, dt);
        e.vx += (s * fwd + c * side - e.vx) * k;
        e.vz += (c * fwd - s * side - e.vz) * k;
    }

    void step(Fighter f, Fighter o, double dt) {
        f.t += dt;
        f.parryT += dt;
        f.calm += dt;
        f.guardT -= dt;
        if (f.calm > 1.5) f.post = Math.max(0, f.post - 12 * dt);
        f.face = turn(f.face, f.aim, ease(f.state == S.ATTACK ? 22 : 12, dt));
        if (f.state == S.ATTACK) {
            Move m = f.move;
            double sp = 0, d = o == null ? 0 : dist(f, o);
            if (d > 1.25 && d < 4.5 && f.t < m.wind)
                sp = Math.min(f == me ? 16 : 3.5, (d - 1.25) / Math.max(.04, m.wind - f.t));
            double k = ease(40, dt);
            f.vx += (Math.sin(f.face) * sp - f.vx) * k;
            f.vz += (Math.cos(f.face) * sp - f.vz) * k;
            if (!f.hit && f.t >= m.wind) {
                f.hit = true;
                if (f == me) for (Fighter e : foes) strike(me, e);
                else strike(f, me);
            }
            if (f.state == S.ATTACK && f.t >= m.wind + m.act + m.rec) f.set(S.FREE);
        } else if (f.state == S.DODGE) {
            double sp = 3 + 12 * Math.max(0, 1 - f.t / .34);
            f.vx = f.dx * sp;
            f.vz = f.dz * sp;
        } else if (f.state != S.FREE) {
            f.vx *= Math.exp(-9 * dt);
            f.vz *= Math.exp(-9 * dt);
        }
        if (f.state == S.DODGE && f.t > .34 || f.state == S.DUCK && f.t > .42 || f.state == S.HOP && f.t > .46
                || f.state == S.HIT && f.t > .32 || f.state == S.DOWN && f.t > 1.3 || f.state == S.FINISH && f.t > .6)
            f.set(S.FREE);
        if (f.state == S.BROKEN && f.t > (f == me ? 1.2 : 3)) { f.post = 40; f.set(S.FREE); }
        f.x += f.vx * dt;
        f.z += f.vz * dt;
        for (int px = -7; px <= 7; px += 14)
            for (int pz = -7; pz <= 7; pz += 14) { // tabrakan pilar
                double ox = f.x - px, oz = f.z - pz, r = Math.hypot(ox, oz);
                if (r < .9 && r > 0) { f.x = px + ox / r * .9; f.z = pz + oz / r * .9; }
            }
        f.x = clamp(f.x, 13.3);
        f.z = clamp(f.z, 13.3);
        animate(f, dt);
    }

    void strike(Fighter a, Fighter d) {
        Move m = a.move;
        if (!d.alive() || d.state == S.DOWN || dist(a, d) > m.reach || Math.cos(angle(a, d) - a.face) < .4) return;
        if (d.state == S.DODGE && d.t < .28 || d.state == S.DUCK && !m.low || d.state == S.HOP && m.low) {
            if (d == me) { focus = Math.min(100, focus + 12); say("HINDAR!"); }
            return;
        }
        d.calm = 0;
        if (d.guard && !m.low && Math.cos(angle(d, a) - d.face) > .3) {
            shake = .08;
            if (d == me && d.parryT < .22) {
                a.post += 34;
                a.set(S.HIT);
                focus = Math.min(100, focus + 18);
                stop = .1;
                say("TANGKIS!");
                check(a);
            } else {
                d.post += m.post;
                d.vx = Math.sin(a.face) * 2;
                d.vz = Math.cos(a.face) * 2;
                check(d);
            }
            return;
        }
        d.hp -= m.dmg;
        d.post += m.post * .6;
        d.guard = false;
        if (d.state != S.BROKEN) d.set(m.knock ? S.DOWN : S.HIT);
        double push = m.knock ? 6 : 2.5;
        d.vx = Math.sin(a.face) * push;
        d.vz = Math.cos(a.face) * push;
        stop = .05;
        shake = m.dmg * .012;
        if (a == me) focus = Math.min(100, focus + 5);
        else combo = 0;
        if (d == token) token = null;
        if (d.hp <= 0) { d.hp = 0; d.set(S.DEAD); }
        else check(d);
    }

    void check(Fighter f) {
        if (f.post < 100 || !f.alive()) return;
        f.post = 100;
        f.guard = false;
        f.set(S.BROKEN);
        if (f == token) token = null;
        say(f == me ? "KUDA-KUDA RUNTUH!" : "RUNTUH! Tekan F");
    }

    // ---------- animasi ----------
    // 0 pinggul, 1 dada, 2 kepala, 3 tangan kiri, 4 tangan kanan, 5 kaki kiri, 6 kaki kanan
    static double[][] base() {
        return new double[][]{{0, .95, 0}, {0, 1.43, .05}, {0, 1.78, .09}, {-.17, 1.45, .43}, {.2, 1.4, .32},
                {-.25, 0, .3}, {.27, 0, -.25}};
    }

    static void blend(double[][] q, int i, double x, double y, double z, double w) {
        q[i][0] += (x - q[i][0]) * w;
        q[i][1] += (y - q[i][1]) * w;
        q[i][2] += (z - q[i][2]) * w;
    }

    static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** IK dua tulang: hasil {siku/lutut, ujung}; (px,py,pz) = arah tekuk. */
    static double[][] ik(double[] a, double[] b, double len, double px, double py, double pz) {
        double x = b[0] - a[0], y = b[1] - a[1], z = b[2] - a[2];
        double d = Math.max(1e-3, Math.sqrt(x * x + y * y + z * z));
        x /= d; y /= d; z /= d;
        d = Math.min(d, len * 1.999);
        double dot = px * x + py * y + pz * z;
        double ox = px - x * dot, oy = py - y * dot, oz = pz - z * dot;
        double h = Math.sqrt(len * len - d * d / 4) / Math.max(1e-3, Math.sqrt(ox * ox + oy * oy + oz * oz));
        return new double[][]{{a[0] + x * d / 2 + ox * h, a[1] + y * d / 2 + oy * h, a[2] + z * d / 2 + oz * h},
                {a[0] + x * d, a[1] + y * d, a[2] + z * d}};
    }

    void animate(Fighter f, double dt) {
        double[][] q = base();
        double s = Math.sin(f.face), c = Math.cos(f.face), twist = 0;
        double vs = f.vx * c - f.vz * s, vf = f.vx * s + f.vz * c, sp = Math.hypot(vs, vf);
        double breath = Math.sin(clock * 2.4 + f.strafe) * .012;
        for (int i = 1; i < 5; i++) q[i][1] += breath;
        if (f.state == S.FREE && sp > .05) { // langkah mengikuti arah gerak
            double amp = Math.min(1, sp / 1.5), stride = Math.max(.18, Math.min(.5, sp * .1));
            f.walk += Math.min(15, sp * 1.2 / stride) * dt;
            for (int i = 0; i < 2; i++) {
                double ph = f.walk + i * Math.PI, off = Math.sin(ph) * stride * amp;
                q[5 + i][0] += vs / sp * off;
                q[5 + i][2] += vf / sp * off;
                q[5 + i][1] += Math.max(0, Math.cos(ph)) * .2 * amp;
                q[3 + i][2] -= off * .25;
                twist += (i == 0 ? .25 : -.25) * off;
            }
            for (int i = 0; i < 5; i++) q[i][1] += (Math.abs(Math.cos(f.walk)) - .6) * .06 * amp;
        }
        double ls = clamp(vs, 6), lf = clamp(vf, 6); // badan condong sesuai kecepatan
        q[1][0] += ls * .025; q[2][0] += ls * .04;
        q[1][2] += lf * .025; q[2][2] += lf * .04;
        if (f.guard) { blend(q, 3, -.1, 1.66, .38, 1); blend(q, 4, .11, 1.62, .36, 1); }
        if (f.state == S.ATTACK || f.state == S.FINISH) {
            Move m = f.state == S.FINISH ? CROSS : f.move;
            double r = f.t / m.wind, e = f.state == S.FINISH ? smooth(f.t / .12) - smooth((f.t - .4) / .2)
                    : r < .55 ? -.3 * smooth(r / .55) // ancang-ancang
                    : r < 1 ? -.3 + 1.3 * (1 - Math.pow(1 - (r - .55) / .45, 3)) // hantam
                    : 1 - smooth((f.t - m.wind - m.act) / m.rec); // tarik kembali
            if (m.limb < 2) {
                blend(q, m.limb == 0 ? 4 : 3, 0, 1.5, 1.15, e);
                twist = (m.limb == 0 ? .6 : -.6) * e;
                q[1][2] += .18 * e; q[2][2] += .18 * e;
            } else if (m.limb == 2) {
                blend(q, 6, .05, 1.3, 1.35, e);
                twist = -.3 * e;
                q[0][2] += .12 * e; q[1][2] -= .18 * e; q[2][2] -= .32 * e;
            } else {
                for (int i = 0; i < 5; i++) q[i][1] -= .45 * e;
                blend(q, 6, -.25, .08, 1.35, e);
                twist = -.7 * e;
            }
        }
        if (f.state == S.DUCK || f.state == S.DODGE)
            for (int i = 0; i < 5; i++) q[i][1] -= f.state == S.DUCK ? .55 : .28;
        if (f.state == S.HOP) { q[5][1] += .35; q[6][1] += .35; }
        if (f.state == S.HIT) {
            double h = Math.sin(Math.PI * Math.min(1, f.t / .32));
            q[1][2] -= .35 * h; q[2][2] -= .6 * h; q[3][0] -= .25 * h; q[4][0] += .25 * h;
        }
        if (f.state == S.BROKEN) {
            q[1][1] -= .18; q[1][2] += .25; q[2][0] += Math.sin(clock * 5) * .1; q[2][1] -= .42; q[2][2] += .5;
            blend(q, 3, -.35, .75, .35, 1); blend(q, 4, .35, .75, .35, 1);
        }
        if (f.state == S.DOWN || f.state == S.DEAD) { blend(q, 3, -.9, 1.15, -.2, 1); blend(q, 4, .9, 1.15, -.2, 1); }
        q[5][1] = Math.max(0, q[5][1]);
        q[6][1] = Math.max(0, q[6][1]);
        double k = ease(f.state == S.ATTACK ? 45 : 18, dt);
        for (int i = 0; i < 7; i++) blend(f.pose, i, q[i][0], q[i][1], q[i][2], k);
        f.twist += (twist - f.twist) * k;
    }

    // ---------- render 3D ----------
    double[] cam(double x, double y, double z) {
        double dx = x - camX, dy = y - CY, dz = z - camZ, s = Math.sin(camYaw), c = Math.cos(camYaw);
        double cx = dx * c - dz * s, cz = dx * s + dz * c;
        return new double[]{cx, dy * Math.cos(PITCH) + cz * Math.sin(PITCH), cz * Math.cos(PITCH) - dy * Math.sin(PITCH)};
    }

    double sx(double[] p) { return getWidth() / 2.0 + p[0] / p[2] * getHeight() * 1.1; }
    double sy(double[] p) { return getHeight() / 2.0 - p[1] / p[2] * getHeight() * 1.1; }

    boolean point(Path2D path, double[] p, boolean first) {
        if (first) path.moveTo(sx(p), sy(p));
        else path.lineTo(sx(p), sy(p));
        return false;
    }

    void poly(Graphics2D g, Color col, double... v) {
        int n = v.length / 3;
        double[][] p = new double[n][];
        for (int i = 0; i < n; i++) p[i] = cam(v[3 * i], v[3 * i + 1], v[3 * i + 2]);
        Path2D path = new Path2D.Double();
        boolean first = true;
        for (int i = 0; i < n; i++) { // clipping bidang dekat
            double[] a = p[i], b = p[(i + 1) % n];
            if (a[2] > NEAR) first = point(path, a, first);
            if ((a[2] > NEAR) != (b[2] > NEAR)) {
                double t = (NEAR - a[2]) / (b[2] - a[2]);
                first = point(path, new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, NEAR}, first);
            }
        }
        if (!first) { g.setColor(col); g.fill(path); }
    }

    void disc(Graphics2D g, Color col, double x, double z, double r) {
        double[] v = new double[36];
        for (int i = 0; i < 12; i++) {
            v[3 * i] = x + Math.cos(i * Math.PI / 6) * r;
            v[3 * i + 1] = .01;
            v[3 * i + 2] = z + Math.sin(i * Math.PI / 6) * r;
        }
        poly(g, col, v);
    }

    void seg(List<Item> out, Color col, double width, double[] a, double[] b) {
        double[] p = cam(a[0], a[1], a[2]), q = cam(b[0], b[1], b[2]);
        if (p[2] > NEAR && q[2] > NEAR) out.add(new Item((p[2] + q[2]) / 2, col, width, p, q));
    }

    static double[] w(Fighter f, double[] p, double tip, double lift) {
        double ct = Math.cos(tip), st = Math.sin(tip), s = Math.sin(f.face), c = Math.cos(f.face);
        double y = p[1] * ct + (p[2] + .3) * st + lift, z = p[2] * ct - (p[1] - .9) * st; // rebah berputar
        return new double[]{f.x + p[0] * c + z * s, y, f.z - p[0] * s + z * c};
    }

    void body(List<Item> out, Fighter f) {
        double[][] p = f.pose;
        Color skin = new Color(222, 170, 126), shirt = f.state == S.BROKEN ? Color.ORANGE : f.color,
                pants = new Color(38, 34, 48);
        double big = f.boss ? 1.3 : 1;
        double tip = f.state == S.DEAD ? Math.PI / 2 * smooth(f.t / .4)
                : f.state == S.DOWN ? Math.PI / 2 * (smooth(f.t / .35) - smooth((f.t - .9) / .4)) : 0;
        double lift = f.state == S.HOP ? .8 * Math.sin(Math.PI * Math.min(1, f.t / .46)) : 0;
        seg(out, shirt, .36 * big, w(f, p[0], tip, lift), w(f, p[1], tip, lift));
        for (int side = -1; side <= 1; side += 2) {
            int i = side < 0 ? 0 : 1;
            double[] sh = {p[1][0] + side * .27 * Math.cos(f.twist), p[1][1] - .03,
                    p[1][2] + side * .27 * Math.sin(f.twist)};
            double[] hip = {p[0][0] + side * .13, p[0][1], p[0][2]};
            double[][] arm = ik(sh, p[3 + i], .42, side * .7, -1, -.4), leg = ik(hip, p[5 + i], .52, side * .1, .4, 1);
            double[] sw = w(f, sh, tip, lift), elbow = w(f, arm[0], tip, lift), hand = w(f, arm[1], tip, lift);
            double[] knee = w(f, leg[0], tip, lift), foot = w(f, leg[1], tip, lift);
            seg(out, shirt, .24 * big, w(f, p[1], tip, lift), sw);
            seg(out, shirt, .17 * big, sw, elbow);
            seg(out, skin, .12 * big, elbow, hand);
            seg(out, skin, .17 * big, hand, new double[]{hand[0], hand[1] + .01, hand[2]});
            seg(out, pants, .21 * big, w(f, hip, tip, lift), knee);
            seg(out, pants, .16 * big, knee, foot);
        }
        double[] h = w(f, p[2], tip, lift);
        seg(out, skin, .36, h, new double[]{h[0], h[1] + .03, h[2]});
        seg(out, f.color.darker(), .13, new double[]{h[0], h[1] + .15, h[2]}, new double[]{h[0], h[1] + .17, h[2]});
    }

    void bar(Graphics2D g, double x, double y, double wd, double ht, double v, Color col) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fill(new Rectangle2D.Double(x, y, wd, ht));
        g.setColor(col);
        g.fill(new Rectangle2D.Double(x, y, wd * Math.max(0, Math.min(1, v)), ht));
    }

    void render(Graphics2D g) {
        int W = getWidth(), H = getHeight();
        g.setPaint(new GradientPaint(0, 0, new Color(45, 30, 72), 0, H / 2f, new Color(240, 132, 70)));
        g.fillRect(0, 0, W, H);
        Graphics2D world = (Graphics2D) g.create();
        world.translate(Math.sin(clock * 61) * shake * 30, Math.cos(clock * 47) * shake * 22);
        poly(world, new Color(116, 98, 84), -14, 0, -14, 14, 0, -14, 14, 0, 14, -14, 0, 14); // tutup celah ubin

        for (int i = -14; i < 14; i += 2)
            for (int j = -14; j < 14; j += 2)
                poly(world, (i + j) / 2 % 2 == 0 ? new Color(125, 106, 90) : new Color(108, 91, 79),
                        i, 0, j, i + 2, 0, j, i + 2, 0, j + 2, i, 0, j + 2);
        double[][] c = {{-14, -14}, {14, -14}, {14, 14}, {-14, 14}};
        for (int i = 0; i < 4; i++) {
            double[] a = c[i], b = c[(i + 1) % 4];
            poly(world, new Color(92 - i * 6, 46, 40), a[0], 0, a[1], b[0], 0, b[1], b[0], 3, b[1], a[0], 3, a[1]);
            poly(world, new Color(190, 140, 70), a[0], 2.7, a[1], b[0], 2.7, b[1], b[0], 3, b[1], a[0], 3, a[1]);
        }
        disc(world, new Color(190, 140, 70), 0, 0, 3);
        disc(world, new Color(115, 80, 65), 0, 0, 2.75);
        for (Fighter f : foes) disc(world, new Color(0, 0, 0, 80), f.x, f.z, .5);
        disc(world, new Color(0, 0, 0, 80), me.x, me.z, .5);

        List<Item> items = new ArrayList<>();
        for (int px = -7; px <= 7; px += 14)
            for (int pz = -7; pz <= 7; pz += 14) {
                int alpha = Math.hypot(px - camX, pz - camZ) < 6 ? 80 : 255; // pilar dekat jadi transparan
                seg(items, new Color(135, 42, 36, alpha), .8, new double[]{px, .4, pz}, new double[]{px, 4, pz});
                seg(items, new Color(255, 200, 90, alpha), .6, new double[]{px, 4.5, pz}, new double[]{px, 4.7, pz});
            }
        for (Fighter f : foes) body(items, f);
        body(items, me);
        items.sort(Comparator.comparingDouble(Item::depth).reversed()); // painter's algorithm
        for (Item i : items) {
            float width = (float) Math.max(1, i.width * H * 1.1 / i.depth);
            world.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            world.setColor(i.color);
            world.draw(new Line2D.Double(sx(i.a), sy(i.a), sx(i.b), sy(i.b)));
        }
        world.dispose();

        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        for (Fighter e : foes) {
            double[] p = cam(e.x, 2.4, e.z);
            if (!e.alive() || p[2] < NEAR) continue;
            float x = (float) sx(p), y = (float) sy(p);
            bar(g, x - 35, y, 70, 5, e.hp / e.max, new Color(225, 60, 60));
            bar(g, x - 35, y + 7, 70, 4, e.post / 100, Color.ORANGE);
            if (e.state == S.ATTACK && e.t < e.move.wind) { // peringatan serangan
                g.setColor(e.move.low ? Color.YELLOW : Color.RED);
                g.drawString(e.move.low ? "!! SAPUAN" : "!", x - (e.move.low ? 36 : 3), y - 6);
            }
        }
        g.setColor(Color.WHITE);
        g.drawString("NYAWA", 20, 22);
        bar(g, 20, 28, 260, 14, me.hp / 100, new Color(80, 200, 110));
        g.setColor(Color.WHITE);
        g.drawString(focus >= 100 ? "FOKUS PENUH - tekan F" : "FOKUS", 20, 62);
        bar(g, 20, 68, 180, 8, focus / 100, new Color(80, 180, 255));
        g.setColor(Color.WHITE);
        g.drawString("Gelombang " + wave + "/3", W - 140, 24);
        bar(g, W / 2.0 - 180, H - 62, 360, 10, me.post / 100, Color.ORANGE);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.drawString("WASD gerak | Klik kiri/J ringan | Klik kanan/K berat | Spasi hindar | Q/E kamera", 20, H - 30);
        g.drawString("Shift tangkis | Shift+S tunduk | Shift+W lompati sapuan | F takedown | R ulang", 20, H - 12);
        String big = !me.alive() ? "KAMU TUMBANG - tekan R"
                : wave == 3 && foes.stream().noneMatch(Fighter::alive) ? "MENANG! - tekan R" : msgT > 0 ? msg : "";
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        g.drawString(big, (W - g.getFontMetrics().stringWidth(big)) / 2, H / 5);
    }

    void run() {
        createBufferStrategy(3);
        BufferStrategy bs = getBufferStrategy();
        Thread timer = new Thread(() -> { // menjaga timer Windows tetap presisi
            try { Thread.sleep(Long.MAX_VALUE); } catch (InterruptedException ignored) { }
        });
        timer.setDaemon(true);
        timer.start();
        int hz = getGraphicsConfiguration().getDevice().getDisplayMode().getRefreshRate();
        long frame = 1_000_000_000L / Math.max(60, hz), last = System.nanoTime(), next = last;
        while (true) {
            long now = System.nanoTime();
            update(Math.min(.05, (now - last) / 1e9));
            last = now;
            Graphics2D g = (Graphics2D) bs.getDrawGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            render(g);
            g.dispose();
            bs.show();
            Toolkit.getDefaultToolkit().sync();
            next = Math.max(next + frame, System.nanoTime() - frame);
            for (long wait; (wait = next - System.nanoTime()) > 0; ) {
                if (wait > 2_000_000) java.util.concurrent.locks.LockSupport.parkNanos(wait - 1_500_000);
                else Thread.onSpinWait();
            }
        }
    }

    public static void main(String[] args) {
        JFrame frame = new JFrame("Pendekar Senja");
        PendekarSenja game = new PendekarSenja();
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.add(game);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        game.requestFocus();
        game.run();
    }
}