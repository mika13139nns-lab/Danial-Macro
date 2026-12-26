// makro-god 0.1.10 — Live driving. Start from the floating panel in game.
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
        if (f.length < 8) {
            log("این پروژه به نسخهٔ ۰٫۱٫۱۰ نیاز دارد");
            break;
        }
        var front = f[6], boost = f[7];
        var safeTime = boost ? (!front && f[3] === 380) : (f[3] > 0 && f[3] <= 158);
        var steer = !dryRun && safeTime && f[1] === 3 && f[2] !== 0 && f[4] > 0;
        roadHold(f[0], steer);
        if (Date.now() >= nextLog) {
            log(front ? "خطر جلو" : (boost ? "نیترو" : labels[f[1]]), " | پلیس احتمالی ", f[4], " | ms ", f[5]);
            nextLog = Date.now() + 1500;
        }
    }
})();
