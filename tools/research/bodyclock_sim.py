"""Can a watch that reads heart rate every 10 minutes find the body clock?

Model (Bowman 2021): HR = a - b*cos(pi/12*(t-c)) + d*steps_per_min + AR(1) noise.
Awake samples only. Fit = GLS with AR(1) whitening, k found by grid.
Error = estimated clock minimum minus true one, hours, wrapped to +-12.
"""
import numpy as np

rng = np.random.default_rng(7)
DT = 10.0                      # minutes between samples on this watch
K5 = 0.934                     # published AR(1) factor per 5-min bin
K = K5 ** (DT / 5.0)


def simulate(days, a, b, c, d, sd_total, bed, wake, jitter, missing):
    """returns t(hours since start), hr, steps/min, for awake samples"""
    n = int(days * 24 * 60 / DT)
    t = np.arange(n) * DT / 60.0
    # noise with the wanted total SD
    e = np.empty(n)
    e[0] = rng.normal(0, sd_total)
    s = sd_total * np.sqrt(1 - K ** 2)
    z = rng.normal(0, s, n)
    for i in range(1, n):
        e[i] = K * e[i - 1] + z[i]
    awake = np.ones(n, bool)
    for day in range(-1, days + 1):
        b0 = day * 24 + bed + rng.normal(0, jitter)
        w0 = day * 24 + 24 + wake + rng.normal(0, jitter)
        awake &= ~((t >= b0) & (t < w0))
    # steps: 65 % of bins still, the rest walking bursts; more by day
    steps = np.where(rng.random(n) < 0.35, rng.gamma(1.2, 18, n), 0.0)
    steps = np.minimum(steps, 120)
    hr = a - b * np.cos(np.pi / 12 * (t - c)) + d * steps + e
    hr = np.round(hr)
    keep = awake & (rng.random(n) > missing)
    return t[keep], hr[keep], steps[keep]


def fit(t, hr, steps):
    X = np.column_stack([np.ones_like(t), np.cos(np.pi / 12 * t),
                         np.sin(np.pi / 12 * t), steps])
    gap = np.round(np.diff(t) * 60 / DT)
    best = None
    for k in (0.0, 0.3, 0.5, 0.6, 0.7, 0.8, 0.87, 0.92, 0.95):
        r = k ** gap
        w = np.sqrt(np.maximum(1 - r ** 2, 1e-9))
        Xw = np.vstack([X[:1], (X[1:] - r[:, None] * X[:-1]) / w[:, None]])
        yw = np.concatenate([hr[:1], (hr[1:] - r * hr[:-1]) / w])
        beta, *_ = np.linalg.lstsq(Xw, yw, rcond=None)
        res = yw - Xw @ beta
        s2 = res @ res / len(yw)
        ll = -0.5 * len(yw) * np.log(s2) - np.log(w).sum()
        if best is None or ll > best[0]:
            cov = s2 * np.linalg.pinv(Xw.T @ Xw)
            best = (ll, beta, cov, k)
    _, beta, cov, k = best
    A, B = beta[1], beta[2]             # = -b cos(w c), -b sin(w c)
    amp = np.hypot(A, B)
    c = (np.arctan2(-B, -A) * 12 / np.pi) % 24
    # delta method SE of c in hours
    g = np.array([-B, A]) / amp ** 2 * 12 / np.pi
    se = float(np.sqrt(g @ cov[1:3, 1:3] @ g))
    return c, amp, se, beta[3], k


def wrap(x):
    return (x + 12) % 24 - 12


def run(days, sd_total, b, trials=400, jitter=0.7, missing=0.08, bed=23.7, wake=7.2):
    err, ses, ds, amps = [], [], [], []
    for _ in range(trials):
        c = 3.5 + rng.normal(0, 1.5)
        t, hr, st = simulate(days, 73.5, b, c, 0.32, sd_total, bed, wake, jitter, missing)
        ce, amp, se, d, _k = fit(t, hr, st)
        err.append(wrap(ce - c)); ses.append(se); ds.append(d); amps.append(amp)
    err = np.array(err); ses = np.array(ses)
    ok = ses < 1.0
    return (np.median(np.abs(err)), np.mean(np.abs(err) < 1), np.mean(np.abs(err) < 2),
            np.mean(ok), np.median(np.abs(err[ok])) if ok.any() else np.nan,
            np.mean(np.abs(err[ok]) < 2) if ok.any() else np.nan,
            np.mean(ds), np.mean(amps))


if __name__ == "__main__":
    for label, sd in (("sigma 6.92 = total SD", 6.92), ("sigma 6.92 = innovation per 5 min", 6.92 / np.sqrt(1 - K5 ** 2)), ("middle, 10 bpm", 10.0)):
        print(f"\n== noise: {label} -> stationary SD {sd:.1f} bpm")
        print("amp days | med|err| h  <1h  <2h | shown(SE<1h)  med|err|  <2h | steps coef  amp")
        for b in (2.5, 4.0, 5.5):
            for days in (2, 7, 14, 21, 28):
                r = run(days, sd, b)
                print(f"{b:3.1f} {days:4d} | {r[0]:8.2f} {r[1]:5.0%} {r[2]:5.0%} | {r[3]:8.0%} {r[4]:9.2f} {r[5]:7.0%} | {r[6]:.3f} {r[7]:.1f}")
