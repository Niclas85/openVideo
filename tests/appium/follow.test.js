import { remote } from 'webdriverio';
import fs from 'node:fs';

const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:appPackage': 'com.openvideo.app.debug',
    'appium:appActivity': 'com.openvideo.app.MainActivity',
    'appium:udid': process.env.APPIUM_UDID || 'emulator-5554',
    'appium:noReset': true,
    'appium:forceAppLaunch': true,
    'appium:newCommandTimeout': 180,
};

const wdOpts = {
    hostname: '127.0.0.1',
    port: Number(process.env.APPIUM_PORT || 4723),
    logLevel: 'info',
    capabilities,
};

function assert(condition, message) {
    if (!condition) {
        throw new Error(`Assertion failed: ${message}`);
    }
}

async function maybeClick(driver, selector, timeout = 2500) {
    const el = await driver.$(selector);
    const exists = await el.waitForExist({ timeout }).then(() => true).catch(() => false);
    if (exists) {
        await el.click();
        return true;
    }
    return false;
}

async function waitForAnyDetectedObject(driver) {
    for (let i = 0; i < 30; i++) {
        const object = await driver.$('~detected_object_0');
        if (await object.isExisting().catch(() => false)) {
            return object;
        }
        await driver.pause(500);
    }
    throw new Error('No detected object hit target appeared');
}

async function run() {
    const driver = await remote(wdOpts);
    let failures = 0;

    try {
        console.log('--- Follow Test: load bundled test video ---');
        const preview = await driver.$('~preview_surface');
        await preview.waitForExist({ timeout: 10000 });
        await maybeClick(driver, '~load_test_video', 8000);
        await driver.pause(2000);

        console.log('--- Follow Test: detect objects ---');
        await maybeClick(driver, '~action_follow', 8000);
        const objectBefore = await waitForAnyDetectedObject(driver);
        await objectBefore.click();

        console.log('--- Follow Test: wait for follow curve and playback movement ---');
        await driver.pause(8000);
        await maybeClick(driver, '~Abspielen', 1000);
        await driver.pause(3000);

        const previewRect = await preview.getElementRect(preview.elementId);
        const objectAfter = await driver.$('~detected_object_0');
        await objectAfter.waitForExist({ timeout: 8000 });
        const objectRect = await objectAfter.getElementRect(objectAfter.elementId);

        const previewCenterX = previewRect.x + previewRect.width / 2;
        const previewCenterY = previewRect.y + previewRect.height / 2;
        const objectCenterX = objectRect.x + objectRect.width / 2;
        const objectCenterY = objectRect.y + objectRect.height / 2;
        const dx = Math.abs(objectCenterX - previewCenterX);
        const dy = Math.abs(objectCenterY - previewCenterY);
        const maxDx = previewRect.width * 0.22;
        const maxDy = previewRect.height * 0.24;

        console.log(`  preview center: ${previewCenterX.toFixed(1)}, ${previewCenterY.toFixed(1)}`);
        console.log(`  object center:  ${objectCenterX.toFixed(1)}, ${objectCenterY.toFixed(1)}`);
        console.log(`  delta:          ${dx.toFixed(1)}, ${dy.toFixed(1)}  allowed: ${maxDx.toFixed(1)}, ${maxDy.toFixed(1)}`);

        const png = await driver.takeScreenshot();
        fs.writeFileSync('follow-screenshot.png', Buffer.from(png, 'base64'));

        assert(dx <= maxDx && dy <= maxDy, 'tracked object should stay near preview center');
        console.log('  OK: followed object is near the preview center');
    } catch (err) {
        failures++;
        console.error('FAIL:', err.message);
    } finally {
        await driver.deleteSession();
    }

    if (failures > 0) {
        process.exit(1);
    }
    console.log('\nFollow Appium test passed.');
}

run().catch(err => {
    console.error('Fatal:', err);
    process.exit(2);
});
