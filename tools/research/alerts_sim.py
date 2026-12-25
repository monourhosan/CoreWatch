"""1. Illness signs: false alarms and hits for rules on nightly heart rate.
   2. Self-experiments: chance of a clear answer after n days per side."""
import numpy as np

rng = np.random.default_rng(11)


def nights(n, sd, phi):
    e = np.empty(n); e[0] = rng.normal(0, sd)
    s = sd * np.sqrt(1 - phi ** 2)
    for i in range(1, n):
        e[i] = phi * e[i - 1] + rng.normal(0, s)
    return 60 + e


def fixed(x, i, need=14):
    """published rule: two nights running >= 4 bpm above the median so far"""
    if i < need: return False
    m = np.median(x[:i - 1])
    return x[i] >= m + 4 and x[i - 1] >= m + 4


def personal(x, i, need=14, win=28, k=2.0):
    """same, but the step is the larger of 4 bpm and k robust SDs, last 28 nights,
    leaving the two nights under test out of the baseline"""
    if i < need: return False
    b = x[max(0, i - 1 - win):i - 1]
    m = np.median(b); r = 1.4826 * np.median(np.abs(b - m))
    lim = m + max(4.0, k * r)
    return x[i] >= lim and x[i - 1] >= lim


def episodes(flags):
    return sum(1 for i, f in enumerate(flags) if f and not (i and flags[i - 1]))


print("sd = night-to-night SD (bpm), phi = carry-over from one night to the next")
print(" sd phi | false episodes per year: published personal | caught (3 nights in a row): +4 +6 +8 +10 bpm, published / personal")
for sd in (1.5, 2.5, 3.5, 4.5):
    for phi in (0.2, 0.5):
        ep = [0, 0]; yrs = 150
        for _ in range(yrs):
            x = nights(365 + 28, sd, phi)
            for j, rule in enumerate((fixed, personal)):
                ep[j] += episodes([rule(x, i, 28) for i in range(28, len(x))])
        hits = []
        for bump in (4, 6, 8, 10):
            h = [0, 0]; tr = 600
            for _ in range(tr):
                x = nights(63, sd, phi); x[60:] += bump
                for j, rule in enumerate((fixed, personal)):
                    h[j] += any(rule(x, i, 28) for i in (61, 62))
            hits.append(f"{h[0]/tr:4.0%}/{h[1]/tr:4.0%}")
        print(f"{sd:3.1f} {phi:3.1f} | {ep[0]/yrs:6.1f} {ep[1]/yrs:6.1f} | " + "  ".join(hits))

print("\nSelf-experiment, randomised on/off days, permutation test p<0.05 (two sided)")
print("effect in SDs | chance of a clear result with n days on each side: 4 7 10 14 21 28")


def power(eff, n, tr=300, perms=400):
    c = 0
    for _ in range(tr):
        a = rng.normal(eff, 1, n); b = rng.normal(0, 1, n)
        z = np.concatenate([a, b]); d = abs(a.mean() - b.mean())
        idx = np.argsort(rng.random((perms, 2 * n)), axis=1)
        zz = z[idx]; dd = np.abs(zz[:, :n].mean(1) - zz[:, n:].mean(1))
        c += ((dd >= d - 1e-12).sum() + 1) / (perms + 1) < 0.05
    return c / tr


for eff in (0.0, 0.3, 0.5, 0.8, 1.2):
    print(f"{eff:4.1f} | " + " ".join(f"{power(eff, n):5.0%}" for n in (4, 7, 10, 14, 21, 28)))

print("\nLooking at 40 habit x score pairs at once with no real effect: false finds")
m = 40
for n in (4, 10, 20):
    cnt = bon = 0; tr = 400
    for _ in range(tr):
        a = rng.normal(0, 1, (m, n)); b = rng.normal(0, 1, (m, 30))
        se = np.sqrt(a.var(1, ddof=1) / n + b.var(1, ddof=1) / 30)
        z = np.abs(a.mean(1) - b.mean(1)) / se
        cnt += (z > 1.96).sum()
    print(f"habit logged on {n:2d} days: {cnt/tr:.1f} of {m} pairs look real by chance")
