import { remote } from 'webdriverio';

const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:appPackage': 'com.openvideo.app.debug',
    'appium:appActivity': 'com.openvideo.app.MainActivity',
    'appium:noReset': true,
    'appium:newCommandTimeout': 180,
};

const wdOpts = {
    hostname: '127.0.0.1',
    port: 4723,
    logLevel: 'warn',
    capabilities,
};

async function maybeClick(driver, selector, timeout = 3000) {
    const el = await driver.$(selector);
    const exists = await el.waitForExist({ timeout }).then(() => true).catch(() => false);
    if (exists) {
        await el.click();
        return true;
    }
    return false;
}

async function waitForDetectedObject(driver) {
    for (let i = 0; i < 40; i++) {
        const object = await driver.$('~detected_object_0');
        if (await object.isExisting().catch(() => false)) {
            return object;
        }
        await driver.pause(400);
    }
    throw new Error('No detected object appeared for the demo recording');
}

async function run() {
    const driver = await remote(wdOpts);

    try {
        const preview = await driver.$('~preview_surface');
        await preview.waitForExist({ timeout: 10000 });
        await driver.pause(900);

        await maybeClick(driver, '~load_test_video', 5000);
        await driver.pause(2200);

        await maybeClick(driver, '~action_follow', 5000);
        await driver.pause(1100);

        const object = await waitForDetectedObject(driver);
        await object.click();
        await driver.pause(9000);

        await maybeClick(driver, '~Abspielen', 1000);
        await driver.pause(5200);

        await maybeClick(driver, '~Pause', 1000);
        await driver.pause(1200);
    } finally {
        await driver.deleteSession();
    }
}

run().catch(err => {
    console.error(err);
    process.exit(1);
});
