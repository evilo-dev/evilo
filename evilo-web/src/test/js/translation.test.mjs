import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import vm from 'node:vm';

const source = await readFile(new URL('../../webMain/resources/translation.js', import.meta.url), 'utf8');

function bridge(Translator, isSecureContext = true) {
    const context = vm.createContext({ isSecureContext, Translator, AbortController });
    vm.runInContext(source, context);
    return context.eviloTranslator;
}

test('unavailable or insecure contexts never advertise a device provider', () => {
    assert.equal(bridge(undefined), undefined);
    assert.equal(bridge({}), undefined);
    assert.equal(bridge({ create() {} }, false), undefined);
});

test('open retains user activation, reuses one local model for a chapter and releases it once', async () => {
    const calls = [];
    let downloads = 0;
    let destroyed = 0;
    let signal;
    const api = bridge({
        async create(options) {
            downloads++;
            signal = options.signal;
            assert.equal(options.sourceLanguage, 'pt-BR');
            assert.equal(options.targetLanguage, 'zh');
            return {
                async translate(text, options) {
                    assert.equal(options.signal, signal);
                    return text === 'Olá' ? '你好' : '再见';
                },
                destroy() { destroyed++; },
            };
        },
    });
    const id = api.open('pt-BR', 'zh');
    assert.equal(downloads, 1, 'create must happen synchronously, not in a later microtask');
    for (const text of ['Olá', 'Tchau']) await api.translate(id, text, (...args) => calls.push(args));
    assert.deepEqual(calls, [[true, '你好'], [true, '再见']]);
    assert.equal(downloads, 1);
    api.close(id);
    api.close(id);
    assert.equal(destroyed, 1);
    assert.ok(signal.aborted);
    await api.translate(id, 'closed', (...args) => calls.push(args));
    assert.deepEqual(calls.at(-1), [false, '']);
});

test('dismiss during model download destroys a late arrival without reading or notifying', async () => {
    let open;
    let destroyed = 0;
    let reads = 0;
    const api = bridge({ create: () => new Promise(resolve => { open = resolve; }) });
    const id = api.open('es', 'en');
    const pending = api.translate(id, 'a', () => assert.fail('stale completion'));
    api.close(id);
    open({ translate() { reads++; }, destroy() { destroyed++; } });
    await pending;
    assert.equal(reads, 0);
    assert.equal(destroyed, 1);
});

test('a late paragraph cannot write to a replacement translation', async () => {
    let finish;
    const started = new Promise(ready => {
        finish = { ready };
    });
    const api = bridge({
        async create() {
            return {
                translate(text) {
                    if (text === 'new') return 'new result';
                    return new Promise(resolve => { finish.resolve = resolve; finish.ready(); });
                },
                destroy() {},
            };
        },
    });
    const first = api.open('es', 'en');
    const pending = api.translate(first, 'old', () => assert.fail('stale paragraph'));
    await started;
    api.close(first);
    const second = api.open('es', 'en');
    assert.notEqual(first, second);
    finish.resolve('old result');
    await pending;
    let result;
    await api.translate(second, 'new', (...args) => { result = args; });
    assert.deepEqual(result, [true, 'new result']);
    api.close(second);
});

test('rejections and invalid output never expose model errors, input or non-string values', async () => {
    assert.equal(bridge({ create() { throw new Error('model unavailable'); } }).open('ja', 'zh'), 0);
    for (const provider of [
        { async create() { throw new Error('not installed'); } },
        ...[null, 5, '  ', { error: 'example' }, new Error('failed on private text')].map(output => ({
            async create() {
                return { translate() { if (output instanceof Error) throw output; return output; }, destroy() {} };
            },
        })),
    ]) {
        const api = bridge(provider);
        const id = api.open('ja', 'zh');
        const calls = [];
        await api.translate(id, 'private text', (...args) => calls.push(args));
        assert.deepEqual(calls, [[false, '']]);
        api.close(id);
    }
});
