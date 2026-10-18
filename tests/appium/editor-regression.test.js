import { remote } from 'webdriverio';

const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:appPackage': 'com.openvideo.app.debug',
    'appium:appActivity': 'com.openvideo.app.MainActivity',
    'appium:udid': process.env.APPIUM_UDID || 'emulator-5554',
    'appium:noReset': true,
    'appium:forceAppLaunch': true,
    'appium:newCommandTimeout': 180,
    'appium:adbExecTimeout': 120000,
    'appium:uiautomator2ServerInstallTimeout': 120000,
    'appium:uiautomator2ServerLaunchTimeout': 120000,
};

const wdOpts = {
    hostname: '127.0.0.1',
    port: Number(process.env.APPIUM_PORT || 4723),
    logLevel: 'warn',
    capabilities,
};

function assert(condition, message) {
    if (!condition) throw new Error(`Assertion failed: ${message}`);
}

async function exists(driver, selector, timeout = 2500) {
    const el = await driver.$(selector);
    return el.waitForExist({ timeout }).then(() => true).catch(() => false);
}

async function clickIfExists(driver, selector, timeout = 2500) {
    const el = await driver.$(selector);
    if (await el.waitForExist({ timeout }).then(() => true).catch(() => false)) {
        await el.click();
        return true;
    }
    return false;
}

async function scrollDown(driver) {
    await driver.execute('mobile: scrollGesture', {
        left: 80,
        top: 900,
        width: 920,
        height: 1050,
        direction: 'up',
        percent: 0.7,
    }).catch(async () => {
        await driver.performActions([{
            type: 'pointer',
            id: 'finger1',
            parameters: { pointerType: 'touch' },
            actions: [
                { type: 'pointerMove', duration: 0, x: 850, y: 1780 },
                { type: 'pointerDown', button: 0 },
                { type: 'pause', duration: 120 },
                { type: 'pointerMove', duration: 650, x: 850, y: 980 },
                { type: 'pointerUp', button: 0 },
            ],
        }]);
        await driver.releaseActions();
    });
}

async function findWithScroll(driver, selector, attempts = 6) {
    for (let i = 0; i < attempts; i++) {
        if (await exists(driver, selector, 800)) return await driver.$(selector);
        await scrollDown(driver);
        await driver.pause(350);
    }
    throw new Error(`Could not find ${selector}`);
}

async function run() {
    const driver = await remote(wdOpts);
    try {
        const preview = await driver.$('~preview_surface');
        await preview.waitForExist({ timeout: 15000 });
        await clickIfExists(driver, '~load_test_video', 8000);
        await driver.pause(2500);

        assert(await exists(driver, '~Videoposition', 8000), 'timeline should be visible after loading test video');

        const textAction = await findWithScroll(driver, '~action_text');
        await textAction.click();
        await driver.pause(800);
        const stickerAction = await findWithScroll(driver, '~action_sticker');
        await stickerAction.click();
        await driver.pause(800);

        await findWithScroll(driver, '~text_overlay_input');
        assert(await exists(driver, '~text_size_slider', 1000), 'text size slider should exist');
        assert(await exists(driver, '~sticker_size_slider', 1000), 'sticker size slider should exist');

        await findWithScroll(driver, '~trim_in');
        assert(await clickIfExists(driver, '~trim_in', 1000), 'trim in should be clickable');
        await driver.pause(600);
        assert(await clickIfExists(driver, '~trim_out', 1000), 'trim out should be clickable');
        await driver.pause(1000);

        assert(await exists(driver, '~text_size_slider', 1000), 'text controls should remain after trimming');
        assert(await exists(driver, '~sticker_size_slider', 1000), 'sticker controls should remain after trimming');

        console.log('Editor regression test passed: trim keeps existing text/sticker edits.');
    } finally {
        await driver.deleteSession();
    }
}

run().catch(err => {
    console.error(err);
    process.exit(1);
});
