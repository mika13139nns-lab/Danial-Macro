// makro-god 0.1.7 — Live driving. Start from the floating panel in game.
(function () {
    var dryRun = false;
    var labels = ["منتظر فلش‌ها", "ماشین پیدا نشد", "ثابت", "در حرکت", "فرمان دستی"];
    var nextLog = 0;
    while (true) {
        var f = roadFrame();
        if (!f.length) {
            sleep(4);
            continue;
        }
        var steer = !dryRun && f[1] === 3 && f[2] !== 0;
        roadHold(f[0], steer);
        if (Date.now() >= nextLog) {
            log(labels[f[1]], " | پلیس احتمالی ", f[4], " | ms ", f[5]);
            nextLog = Date.now() + 1500;
        }
    }
})();
