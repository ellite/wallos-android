<?php
// Prints billing results computed by the server code, for the Kotlin port to match.
// Usage: php dev/gen_fixtures.php <path to a Wallos checkout>
require rtrim($argv[1] ?? '../Wallos', '/') . '/includes/payment_schedule.php';

mt_srand(1);
$edges = ['2024-01-31', '2024-02-29', '2025-02-28', '2026-03-31', '2026-04-30', '2026-12-31', '2027-01-30'];
$date = fn() => mt_rand(0, 2) === 0 ? $GLOBALS['edges'][mt_rand(0, 6)]
    : date('Y-m-d', gmmktime(0, 0, 0, 1, 1, 2023) + mt_rand(0, 1800) * 86400);
$near = fn($from, $days) => (new DateTime($from))->modify(sprintf('%+d days', mt_rand(-$days, $days)))->format('Y-m-d');

for ($i = 0; $i < 3000; $i++) {
    $cycle = mt_rand(1, 4);
    $frequency = mt_rand(0, 4) === 0 ? mt_rand(5, 40) : mt_rand(1, 4);
    $next = $date();
    $today = new DateTime($near($next, 500));
    $paid = mt_rand(0, 1) ? $near($today->format('Y-m-d'), 60) : '';
    // An anchor that agrees with the date, one that does not, or none.
    $kind = mt_rand(0, 2);
    $anchor = $kind === 0 ? '' : ($kind === 1 ? '2020-01-' . sprintf('%02d', mt_rand(28, 31)) : $date());
    $start = mt_rand(0, 1) ? $near($next, 900) : '';

    $period = wallos_billing_period($next, $cycle, $frequency, $anchor ?: null, $today);
    // isPaidThisCycle and getSubscriptionProgress read the clock, so their
    // rules are restated here over a fixed day.
    $isPaid = false;
    if ($paid !== '') {
        $p = new DateTime($paid);
        $n = new DateTime($next);
        $isPaid = $today > $n ? $p >= $n && $p <= wallos_shift_cycles($n, 1, $cycle, $frequency, $anchor ?: null)
            : $p >= $period[0] && $p <= $n;
    }
    $progress = floor($period[0]->diff($today)->days / max(1, $period[0]->diff($period[1])->days) * 100);

    echo implode("\t", [
        $cycle, $frequency, $next, $anchor, $today->format('Y-m-d'), $paid, $start,
        $period[0]->format('Y-m-d'), $period[1]->format('Y-m-d'), (int) $isPaid, (int) $progress,
        wallos_advance_payment($next, $frequency, $cycle, $today, false, $anchor ?: null)->format('Y-m-d'),
        wallos_advance_payment($next, $frequency, $cycle, $today, true, $anchor ?: null)->format('Y-m-d'),
        wallos_anchor_date($start ?: null, $next, $cycle, $frequency),
        wallos_current_anchor($anchor ?: null, $next) ?? $next,
    ]), "\n";
}
