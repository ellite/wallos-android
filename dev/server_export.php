<?php
// Writes an export made by the server code, as test data for the app.
// Usage: php dev/server_export.php <path to a Wallos checkout>
$root = rtrim($argv[1] ?? '../Wallos', '/');
require $root . '/tests/bootstrap.php';
require $root . '/includes/user_data_transfer.php';

$db = wallos_test_open_database();
wallos_test_create_user($db, 1, 'alice');
$logos = sys_get_temp_dir() . '/wallos-export-' . uniqid();
mkdir($logos);
copy($root . '/images/icon/favicon-32x32.png', $logos . '/netflix.png');

$eur = wallos_test_currency_id(1, 0);
$usd = wallos_test_currency_id(1, 1);
$db->exec("UPDATE currencies SET rate = 1.25 WHERE id = $usd");
$db->exec('UPDATE user SET budget = 80 WHERE id = 1');
$db->exec("INSERT INTO categories (id, name, user_id) VALUES (500, 'Fun &amp; Games', 1)");
$db->exec("INSERT INTO household (id, name, email, user_id) VALUES (500, 'Ana', 'ana@example.com', 1)");
$db->exec("INSERT INTO folders (id, name, color, \"order\", user_id) VALUES (500, 'Media', '#112233', 1, 1)");
$db->exec("INSERT INTO payment_methods (id, name, icon, user_id) VALUES (500, 'Card', 'images/uploads/icons/creditcard.png', 1)");
$db->exec("INSERT INTO subscriptions (id, user_id, name, price, currency_id, next_payment, start_date, anchor_date, cycle, frequency,
    notes, url, payment_method_id, payer_user_id, category_id, folder_id, logo, inactive, notify, notify_days_before)
    VALUES (500, 1, 'Netflix &quot;HD&quot;', 12.5, $usd, '2027-02-28', '2027-01-31', '2027-01-31', 3, 1,
    '**bold** <x>', 'https://example.com/?a=1&amp;b=2', 500, 500, 500, 500, 'netflix.png', 0, 1, 3)");
$db->exec("INSERT INTO subscriptions (id, user_id, name, price, currency_id, next_payment, cycle, frequency, inactive, replacement_subscription_id)
    VALUES (501, 1, 'Old', 5, $eur, '2027-03-01', 3, 1, 1, 500)");
saveSubscriptionPayers($db, 500, [500]);
saveSubscriptionCategories($db, 500, [500]);

echo json_encode(wallos_export_user_data($db, 1, $logos), JSON_PRETTY_PRINT), "\n";
