/**
 * Registers this plugin as a provider for Gerrit's "Review Agent" chat panel.
 *
 * - chat(): a question about the change is answered by the AI backend; a prompt starting with
 *   "/" is a command (/review, /review_last, /directive) that is sent to the review bot.
 * - getModels()/getActions(): the models to select from, and the actions of the splash page:
 *   commands (terminal icon) and configured prompts that are sent as a question (chat icon).
 * - A button of the commands of the repository page, to edit the ai-code-review.config file of
 *   the project (prompts of the chat panel), like "Edit Repo Config" does for project.config.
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

  const loadModels = change => plugin.restApi().get(endpoint(change, 'models'));

  // The details of a command show the comment that is posted: "@bot /review --model=<default model>"
  const commandActions = models => {
    // The commands are refused by the server when the reviews are not enabled for the project
    if (models.review_enabled === false) return [];
    const model = models.default_model || (models.models || [])[0];
    const bot = models.gerrit_user_name;
    return COMMAND_ACTIONS.map(action => {
      if (!bot) return action;
      const option = model ? ` --model=${/\s/.test(model) ? `"${model}"` : model}` : '';
      return {...action, initial_user_prompt: `@${bot} ${action.initial_user_prompt}${option}`};
    });
  };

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

  // "Edit AI code review config", among the commands of the repository page (endpoint
  // "repo-command", which sets the property repoName). Like "Edit Repo Config", it creates a
  // work-in-progress change on refs/meta/config and opens its editor on the file.
  const CONFIG_TAG = 'ai-code-review-config-command';
  const CONFIG_FILE = `${plugin.getPluginName()}.config`;
  const CONFIG_BRANCH = 'refs/meta/config';
  // A file that does not exist yet is created (with a line break only) so that it can be edited
  const NEW_FILE_CONTENT = '\n';

  class ConfigCommand extends HTMLElement {
    set repoName(value) {
      this.repo = value;
    }

    get repoName() {
      return this.repo;
    }

    connectedCallback() {
      if (this.built) return;
      this.built = true;
      this.innerHTML =
        '<h2 class="heading-2">Edit AI code review config</h2>' +
        '<div><p>Creates a work-in-progress change that allows to edit the ' +
        `<code>${CONFIG_FILE}</code> file in the <code>${CONFIG_BRANCH}</code> branch ` +
        '(prompts of the Review Agent chat panel) and send the modifications for review.</p></div>' +
        '<div><gr-button>Edit AI Code Review Config</gr-button></div>';
      this.button = this.querySelector('gr-button');
      this.button.addEventListener('click', () => this.edit());
    }

    notify(message) {
      this.dispatchEvent(
        new CustomEvent('show-alert', {detail: {message}, bubbles: true, composed: true})
      );
    }

    // Whether the file already exists in the branch
    fileExists() {
      const url =
        `/projects/${encodeURIComponent(this.repo)}/branches/${encodeURIComponent(CONFIG_BRANCH)}` +
        `/files/${encodeURIComponent(CONFIG_FILE)}/content`;
      return plugin
        .restApi()
        .fetch('GET', url, null, () => {})
        .then(res => res.ok);
    }

    edit() {
      this.button.loading = true;
      let change;
      this.fileExists()
        .then(exists =>
          plugin
            .restApi()
            .post('/changes/', {
              project: this.repo,
              branch: CONFIG_BRANCH,
              subject: 'Edit AI Code Review Config',
              work_in_progress: true,
            })
            .then(created => {
              change = created;
              if (exists) return undefined;
              return plugin
                .restApi()
                .fetch(
                  'PUT',
                  `/changes/${change.id}/edit/${encodeURIComponent(CONFIG_FILE)}`,
                  NEW_FILE_CONTENT,
                  () => {},
                  'text/plain'
                )
                .then(res => {
                  if (!res.ok) {
                    throw new Error(`the new file could not be created (HTTP ${res.status})`);
                  }
                });
            })
        )
        .then(() => {
          this.notify('Navigating to change');
          const base = plugin.screenUrl().replace(/\/x\/[^/]+$/, '');
          window.location.assign(
            `${base}/c/${encodeURIComponent(change.project)}/+/${change._number}/1/` +
              `${encodeURIComponent(CONFIG_FILE)},edit`
          );
        })
        .catch(e => {
          this.notify(`Failed to create change: ${e && e.message ? e.message : e}`);
        })
        .finally(() => {
          this.button.loading = false;
        });
    }
  }

  customElements.define(CONFIG_TAG, ConfigCommand);
  plugin.registerCustomComponent('repo-command', CONFIG_TAG);

  // Adds a copy button to the "Capability details" dialog of the action buttons.
  // The dialog belongs to Gerrit's own <splash-page-action> element, so the button
  // is injected after the element has rendered. Failures are ignored on purpose.
  function addCopyButton(el) {
    try {
      const root = el.shadowRoot;
      const text = el.action && el.action.initial_user_prompt;
      const title = root && root.querySelector('.modal-row-title');
      if (!text || !title || title.querySelector('.ai-code-review-copy')) return;
      // The component of Gerrit used for the copy of the commit hash and so on.
      const copy = document.createElement('gr-copy-clipboard');
      copy.className = 'ai-code-review-copy';
      copy.text = text;
      copy.hideInput = true;
      copy.hasTooltip = true;
      copy.smallIcon = true;
      copy.buttonTitle = 'Copy to clipboard';
      copy.copyTargetName = 'Instruction';
      copy.style.display = 'inline-block';
      copy.style.verticalAlign = 'middle';
      copy.style.marginLeft = '8px';
      title.appendChild(copy);
    } catch (e) {
      // ignore
    }
  }

  // The text of a command shows the model selected in the panel (the button sends that one)
  function selectedCommandText(el) {
    const action = el.action;
    if (!action || !/^@\S+ \/review/.test(action.initial_user_prompt || '')) return null;
    let model;
    const sub = el.getChatModel().selectedModelId$.subscribe(id => (model = id));
    sub.unsubscribe();
    if (!model) return null;
    const option = ` --model=${/\s/.test(model) ? `"${model}"` : model}`;
    return action.initial_user_prompt.replace(/\s+--model=("[^"]*"|\S+)/, '') + option;
  }

  function showSelectedModel(el) {
    try {
      const textEl = el.shadowRoot.querySelector('.modal-row-text');
      const copy = el.shadowRoot.querySelector('.ai-code-review-copy');
      const text = textEl && copy ? selectedCommandText(el) : null;
      if (!text) return;
      // The text node of Gerrit is hidden, not changed, as its template updates it
      textEl.style.display = 'none';
      let shown = textEl.parentElement.querySelector('.ai-code-review-text');
      if (!shown) {
        shown = document.createElement('div');
        shown.className = `${textEl.className} ai-code-review-text`;
        textEl.after(shown);
      }
      shown.textContent = text;
      copy.text = text;
    } catch (e) {
      // ignore
    }
  }

  customElements.whenDefined('splash-page-action').then(() => {
    const proto = customElements.get('splash-page-action').prototype;
    // The message shown in the conversation is the text of the action: use the selected model
    const handleAction = proto.handleAction;
    if (handleAction) {
      proto.handleAction = function (...args) {
        try {
          const text = selectedCommandText(this);
          if (text) this.action.initial_user_prompt = text;
        } catch (e) {
          // ignore
        }
        return handleAction.apply(this, args);
      };
    }
    for (const name of ['updated', 'displayDetailsCard']) {
      const original = proto[name];
      proto[name] = function (...args) {
        const result = original ? original.apply(this, args) : undefined;
        addCopyButton(this);
        showSelectedModel(this);
        return result;
      };
    }
  });

  plugin.aiCodeReview().register({
    supports_add_context: false,
    supports_history: false,
    supports_more_menu: false,
    supports_this_change: true,

    getModels(change) {
      return loadModels(change).then(res => ({
          models: res.models.map(id => ({
            model_id: id,
            short_text: id,
            full_display_text: id,
          })),
          default_model_id: res.default_model || res.models[0],
        }));
    },

    getActions(change) {
      return Promise.all([loadPrompts(change), loadModels(change).catch(() => ({}))]).then(
        ([prompts, models]) => ({
        actions: [
          {
            id: 'free-chat',
            action_type: ACTION_FREE_CHAT,
            display_text: 'Ask a question',
          },
          ...commandActions(models).map(withDefaults),
          ...promptActions(prompts).map(withDefaults),
        ],
        default_action_id: 'free-chat',
      }));
    },

    chat(req, listener) {
      // "@ai_review /review" is accepted as well as "/review"
      // The model of the panel is used, not the one written in the text of the button
      const prompt = (req.prompt || '')
        .trim()
        .replace(/^@\S+\s+(?=\/)/, '')
        .replace(/\s+--model=("[^"]*"|\S+)/, '');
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
