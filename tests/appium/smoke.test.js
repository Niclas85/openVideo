import { remote } from 'webdriverio';

const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:appPackage': 'com.openvideo.app.debug',
    'appium:appActivity': 'com.openvideo.app.MainActivity',
    'appium:noReset': true,
    'appium:newCommandTimeout': 120,
};

const wdOpts = {
    hostname: '127.0.0.1',
    port: 4723,
    logLevel: 'info',
    capabilities,
};

function assert(condition, message) {
    if (!condition) {
        throw new Error(`Assertion failed: ${message}`);
    }
}

async function run() {
    const driver = await remote(wdOpts);
    let failures = 0;

    try {
        console.log('--- Test 1: App started ---');
        const pkg = await driver.getCurrentPackage();
        assert(pkg === 'com.openvideo.app.debug', `expected debug package, got ${pkg}`);
        console.log(`  OK: current package = ${pkg}`);

        console.log('--- Test 2: Editor hint text is shown ---');
        const hint = await driver.$('~preview_hint');
        await hint.waitForExist({ timeout: 5000 });
        console.log('  OK: hint visible');

        console.log('--- Test 3: Tap-to-Edit opens context menu ---');
        const previewSurface = await driver.$('~preview_surface');
        const rect = await previewSurface.getElementRect(previewSurface.elementId);
        const cx = Math.floor(rect.x + rect.width / 2);
        const cy = Math.floor(rect.y + rect.height / 2);
        await driver.action('pointer')
            .move({ x: cx, y: cy })
            .down()
            .pause(50)
            .up()
            .perform();
        await driver.pause(500);

        const zoomBtn = await driver.$('~action_zoom');
        const zoomBtnExists = await zoomBtn.waitForExist({ timeout: 3000 }).then(() => true).catch(() => false);
        assert(zoomBtnExists, 'expected zoom action button after tap on preview');
        console.log('  OK: context menu appeared with Zoom action');

        console.log('--- Test 4: Screenshot ---');
        const png = await driver.takeScreenshot();
        const fs = await import('node:fs');
        fs.writeFileSync('smoke-screenshot.png', Buffer.from(png, 'base64'));
        console.log('  OK: smoke-screenshot.png written');

    } catch (err) {
        failures++;
        console.error('FAIL:', err.message);
    } finally {
        await driver.deleteSession();
    }

    if (failures > 0) {
        process.exit(1);
    } else {
        console.log('\nAll smoke tests passed.');
    }
}

run().catch(err => {
    console.error('Fatal:', err);
    process.exit(2);
});
