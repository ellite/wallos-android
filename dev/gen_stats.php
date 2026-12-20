<?php
// Writes core/src/test/resources/server_stats.json by running the server's own
// statistics code over made-up subscriptions: php dev/gen_stats.php <wallos dir>
$wallos = rtrim($argv[1], '/');
require_once $wallos . '/includes/price_histogram.php';
require_once $wallos . '/includes/payment_schedule.php';

mt_srand(7);
$today = new DateTime('today');
$subscriptions = [];
for ($i = 1; $i <= 120; $i++) {
    $cycle = mt_rand(1, 5);
    $next = (clone $today)->modify('+' . mt_rand(-10, 200) . ' days');
    $anchor = in_array($cycle, [3, 4]) && mt_rand(0, 3) === 0 ? (clone $next)->modify('last day of this month')->format('Y-m-d') : null;
    if ($anchor !== null) {
        $next = new DateTime($anchor);
    }
    $subscriptions[] = [
        'id' => $i, 'name' => "S$i", 'price' => mt_rand(0, 20000) / 100, 'currency_id' => 1, 'cycle' => $cycle,
        'frequency' => $cycle === 5 ? 1 : mt_rand(1, $cycle === 1 ? 45 : 5),
        'next_payment' => $next->format('Y-m-d'), 'anchor_date' => $anchor,
        'start_date' => mt_rand(0, 2) ? (clone $today)->modify('-' . mt_rand(-30, 2500) . ' days')->format('Y-m-d') : null,
        'inactive' => mt_rand(0, 5) === 0 ? 1 : 0, 'auto_renew' => mt_rand(0, 1), 'payment_method_id' => 1,
        'logo' => '',
    ];
}

// What stats_extra_calculations.php expects to find.
function getPricePerMonth($cycle, $frequency, $price)
{
    $frequency = max(1, (int) $frequency);
    return [1 => $price * (30 / $frequency), 2 => $price * (4.35 / $frequency), 3 => $price / $frequency, 4 => $price / (12 * $frequency), 5 => 0][$cycle];
}
function getPriceConverted($price, $currency, $database, $userId)
{
    return $price;
}
function translate($key, $i18n)
{
    return $key;
}
$db = new SQLite3(':memory:');
$db->exec('CREATE TABLE currencies (id INTEGER, code TEXT, user_id INTEGER)');
$userId = 1;
$userData = [];
$i18n = [];
$lang = 'en';
$budget = 900;
$totalCostPerMonth = 1;
$activeSubscriptions = 1;
// Month labels are not compared, and the intl extension may be missing.
if (!class_exists('IntlDateFormatter')) {
    class IntlDateFormatter
    {
        const SHORT = 3;
        const NONE = -1;
        public function __construct(...$arguments) {}
        public function format($date) { return $date->format('M y'); }
    }
}
require $wallos . '/includes/stats_extra_calculations.php';

$out = [
    'today' => $today->format('Y-m-d'),
    'budget' => $budget,
    'subscriptions' => $subscriptions,
    'projection' => array_column($projectionDataPoints, 'y'),
    'months_over_budget' => $monthsOverBudget,
    'lifetime' => $totalLifetimeSpend,
    'top_lifetime' => array_column($lifetimeDataPoints, 'y'),
    'oldest' => $oldestSubscription['years'],
    'average_age' => $averageSubscriptionAge,
    'new_per_year' => array_column($newPerYearDataPoints, 'y'),
    'histogram' => array_column($histogramDataPoints, 'y'),
];
file_put_contents(__DIR__ . '/../core/src/test/resources/server_stats.json', json_encode($out));
