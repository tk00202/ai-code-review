/**
 * Registers this plugin as a provider for Gerrit's "Review Agent" chat panel.
 * Minimal implementation: chat() plus the static getModels()/getActions() that
 * the panel needs before it becomes usable.
 */
Gerrit.install(plugin => {
  const ACTION_FREE_CHAT = 1;
  const changeRef = change =>
    `${encodeURIComponent(change.project)}~${change._number}`;

  plugin.aiCodeReview().register({
    supports_add_context: false,
    supports_history: false,
    supports_more_menu: false,
    supports_this_change: true,

    getModels(change) {
      return plugin
        .restApi()
        .get(`/changes/${changeRef(change)}/${plugin.getPluginName()}~models`)
        .then(res => ({
          models: res.models.map(id => ({
            model_id: id,
            short_text: id,
            full_display_text: id,
          })),
          default_model_id: res.default_model || res.models[0],
        }));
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
      plugin
        .restApi()
        .post(`/changes/${changeRef(req.change)}/${plugin.getPluginName()}~chat`, {
          prompt: req.prompt,
          model: req.model_name,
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
