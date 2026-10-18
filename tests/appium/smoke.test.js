import { remote } from 'webdriverio';

const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:appPackage': 'com.openvideo.app.debug',
    'appium:appActivity': 'com.openvideo.app.MainActivity',
    'appium:udid': process.env.APPIUM_UDID || 'emulator-5554',
    'appium:noReset': true,
    'appium:forceAppLaunch': true,
    'appium:newCommandTimeout': 120,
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

async function run() {
    const driver = await remote(wdOpts);
    let failures = 0;

    try {
        console.log('--- Test 1: App started ---');
        const pkg = await driver.getCurrentPackage();
        assert(pkg === 'com.openvideo.app.debug', `expected debug package, got ${pkg}`);
        console.log(`  OK: current package = ${pkg}`);

        console.log('--- Test 2: Editor preview is shown ---');
        const previewSurface = await driver.$('~preview_surface');
        await previewSurface.waitForExist({ timeout: 10000 });
        console.log('  OK: preview visible');

        console.log('--- Test 3: Open bundled video or retain restored project ---');
        const testVideo = await driver.$('~load_test_video');
        if (await testVideo.isExisting()) {
            await driver.$('~preview_hint').waitForExist({ timeout: 5000 });
            await testVideo.click();
        }

        const timeline = await driver.$('~Videoposition');
        await timeline.waitForExist({ timeout: 10000 });
        const saveReady = await driver.$('~save_project');
        await driver.waitUntil(() => saveReady.isEnabled(), {
            timeout: 10000, timeoutMsg: 'No video project loaded',
        });
        console.log('  OK: timeline visible');

        console.log('--- Test 4: Tap-to-Edit selects a focus point ---');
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

        // Small screens scroll the editor, so off-screen actions must be brought
        // into view just as a person would. Never clear saved app data for setup.
        const followAction = await driver.$(
            'android=new UiScrollable(new UiSelector().scrollable(true)).setAsVerticalList().scrollIntoView(new UiSelector().description("action_follow"))',
        );
        await followAction.waitForExist({ timeout: 5000 });
        console.log('  OK: editor actions visible after preview tap');

        console.log('--- Test 5: Save and reopen project ---');
        const saveProject = await driver.$('~save_project');
        await saveProject.waitForExist({ timeout: 5000 });
        await saveProject.click();
        await driver.pause(1000);

        const loadProject = await driver.$('~load_project');
        await loadProject.waitForExist({ timeout: 5000 });
        await loadProject.click();

        const savedProject = await driver.$(
            'android=new UiSelector().descriptionStartsWith("load_saved_project_")',
        );
        await savedProject.waitForExist({ timeout: 5000 });
        await savedProject.click();
        const loadedMessage = await driver.$(
            'android=new UiSelector().textContains("Projekt geladen")',
        );
        await loadedMessage.waitForExist({ timeout: 15000 });
        console.log('  OK: saved project reopened');

        console.log('--- Test 6: Screenshot ---');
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
