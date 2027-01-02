// Web bridge shared by the JS and Wasm launchers. A model belongs to one dialog operation.
(() => {
  if (!globalThis.isSecureContext || typeof globalThis.Translator?.create !== 'function') return;
  const sessions = new Map();
  let nextId = 0;
  globalThis.eviloTranslator = {
    open(sourceLanguage, targetLanguage) {
      const id = ++nextId;
      const controller = new AbortController();
      const session = { controller };
      sessions.set(id, session);
      try {
        // Start inside the user's gesture, not after a render or an availability round trip.
        session.ready = globalThis.Translator.create({ sourceLanguage, targetLanguage, signal: controller.signal })
          .then(model => {
            if (!sessions.has(id)) { model.destroy(); return null; }
            session.model = model;
            return model;
          }).catch(() => null);
      } catch {
        sessions.delete(id);
        return 0;
      }
      return id;
    },
    async translate(id, text, complete) {
      const session = sessions.get(id);
      if (!session) { complete(false, ''); return; }
      let result;
      try {
        const model = await session.ready;
        if (model && sessions.has(id)) result = await model.translate(text, { signal: session.controller.signal });
      } catch { /* The host reports a localized, non-sensitive failure. */ }
      if (sessions.has(id)) {
        const valid = typeof result === 'string' && result.trim().length > 0;
        complete(valid, valid ? result : '');
      }
    },
    close(id) {
      const session = sessions.get(id);
      if (!session) return;
      sessions.delete(id);
      session.controller.abort();
      session.model?.destroy();
    },
  };
})();
