/**
 * Registers this plugin as a provider for Gerrit's "Review Agent" chat panel.
 *
 * - chat(): a question about the change is answered by the AI backend; a prompt starting with
 *   "/" is a command (/review, /review_last, /directive) that is sent to the review bot.
 * - getModels()/getActions(): the models to select from, and the actions of the splash page:
 *   commands (terminal icon) and configured prompts that are sent as a question (chat icon).
 */
Gerrit.install(plugin => {
  const ACTION_FREE_CHAT = 1;
  const ACTION_CUSTOM = 6;

  const changeRef = change =>
    `${encodeURIComponent(change.project)}~${change._number}`;
  const endpoint = (change, name) =>
    `/changes/${changeRef(change)}/${plugin.getPluginName()}~${name}`;

  const COMMAND_ACTIONS = [
    {
      id: 'review',
      display_text: 'Review this change',
      subtext: '/review (command)',
      hover_text: 'Review the whole change (/review)',
      initial_user_prompt: '/review',
    },
    {
      id: 'review-last',
      display_text: 'Review the last patch set',
      subtext: '/review_last (command, no vote)',
      hover_text: 'Review only the last patch set (/review_last). No vote is cast.',
      initial_user_prompt: '/review_last',
    },
  ].map(action => ({...action, icon: 'terminal'}));

  const withDefaults = action => ({
    ...action,
    action_type: ACTION_CUSTOM,
    enable_splash_page_card: true,
    enable_send_without_input: true,
  });

  const loadPrompts = change =>
    plugin
      .restApi()
      .get(endpoint(change, 'prompts'))
      .then(res => res.prompts || [])
      .catch(() => []);

  // A prompt is sent as a question about the change
  const promptActions = prompts =>
    prompts.map(p => ({
      id: `prompt-${p.id}`,
      display_text: p.title,
      subtext: 'Prompt',
      hover_text: p.text.length > 300 ? `${p.text.slice(0, 300)}...` : p.text,
      initial_user_prompt: p.text,
      icon: 'chat',
    }));

  // The panel appends the text of the parts with the same id, so it can be sent piece by piece
  const emit = (listener, text) =>
    listener.emitResponse({
      response_parts: [{id: 0, text}],
      references: [],
      citations: [],
      timestamp_millis: Date.now(),
    });

  const respond = (listener, text) => {
    emit(listener, text);
    listener.done();
  };

  // The answer of ~chat is plain text sent as a stream (aiStreamOutput), or JSON otherwise
  const readAnswer = (listener, res) => {
    if (!res.ok) {
      return res.text().then(text => {
        throw new Error(text || `HTTP ${res.status}`);
      });
    }
    if ((res.headers.get('content-type') || '').includes('json')) {
      return res
        .text()
        .then(text => respond(listener, JSON.parse(text.replace(/^\)\]\}'/, '')).text));
    }
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    const pump = () =>
      reader.read().then(({done, value}) => {
        const text = decoder.decode(value, {stream: !done});
        if (text) {
          emit(listener, text);
        }
        if (done) {
          listener.done();
          return undefined;
        }
        return pump();
      });
    return pump();
  };

  const fail = (listener, e) => {
    listener.emitError(e && e.message ? e.message : String(e));
    listener.done();
  };

  plugin.aiCodeReview().register({
    supports_add_context: false,
    supports_history: false,
    supports_more_menu: false,
    supports_this_change: true,

    getModels(change) {
      return plugin
        .restApi()
        .get(endpoint(change, 'models'))
        .then(res => ({
          models: res.models.map(id => ({
            model_id: id,
            short_text: id,
            full_display_text: id,
          })),
          default_model_id: res.default_model || res.models[0],
        }));
    },

    getActions(change) {
      return loadPrompts(change).then(prompts => ({
        actions: [
          {
            id: 'free-chat',
            action_type: ACTION_FREE_CHAT,
            display_text: 'Ask a question',
          },
          ...COMMAND_ACTIONS.map(withDefaults),
          ...promptActions(prompts).map(withDefaults),
        ],
        default_action_id: 'free-chat',
      }));
    },

    chat(req, listener) {
      // "@ai_review /review" is accepted as well as "/review"
      const prompt = (req.prompt || '').trim().replace(/^@\S+\s+(?=\/)/, '');
      if (prompt.startsWith('/')) {
        plugin
          .restApi()
          .post(endpoint(req.change, 'command'), {command: prompt, model: req.model_name})
          .then(res => respond(listener, res.text))
          .catch(e => fail(listener, e));
        return;
      }
      plugin
        .restApi()
        .fetch('POST', endpoint(req.change, 'chat'), {
          prompt: req.prompt,
          model: req.model_name,
        })
        .then(res => readAnswer(listener, res))
        .catch(e => fail(listener, e));
    },
  });
});
