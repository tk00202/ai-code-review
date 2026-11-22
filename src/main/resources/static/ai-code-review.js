/**
 * Registers this plugin as a provider for Gerrit's "Review Agent" chat panel.
 * Minimal implementation: chat() plus the static getModels()/getActions() that
 * the panel needs before it becomes usable.
 */
Gerrit.install(plugin => {
  const ACTION_FREE_CHAT = 1;

  plugin.aiCodeReview().register({
    supports_add_context: false,
    supports_history: false,
    supports_more_menu: false,
    supports_this_change: true,

    getModels() {
      return Promise.resolve({
        models: [
          {model_id: 'default', short_text: 'Default', full_display_text: 'Default model'},
        ],
        default_model_id: 'default',
      });
    },

    getActions() {
      return Promise.resolve({
        actions: [
          {
            id: 'free-chat',
            action_type: ACTION_FREE_CHAT,
            display_text: 'Ask a question',
          },
        ],
        default_action_id: 'free-chat',
      });
    },

    chat(req, listener) {
      const changeId = `${encodeURIComponent(req.change.project)}~${req.change._number}`;
      plugin
        .restApi()
        .post(`/changes/${changeId}/${plugin.getPluginName()}~chat`, {
          prompt: req.prompt,
        })
        .then(res => {
          listener.emitResponse({
            response_parts: [{id: 0, text: res.text}],
            references: [],
            citations: [],
            timestamp_millis: Date.now(),
          });
          listener.done();
        })
        .catch(e => {
          listener.emitError(e && e.message ? e.message : String(e));
          listener.done();
        });
    },
  });
});
