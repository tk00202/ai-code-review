# AI Code Review Gerrit Plugin

## Starting Point
This plugin has been based on the initial chatGPT plugin available on github: [chatgpt-code-review-gerrit-plugin](https://github.com/amarula/chatgpt-code-review-gerrit-plugin/)

A full history of the previous plugin is in the branch: gerrithub-chatgpt-code-review/main.

The requirement of the updated plugin was to abstract the chatGPT specific nature of the plugin and to provide a more
generic naming point, and set of configuration and API naming that used the openAPI specification that is
common between chatGPT and other private AI service providers.

## Features

This plugin allows you to use different AI Chat services, e.g. ChatGPT or OLLAMA for code review in Gerrit conveniently.
After submitting a Patch Set, OpenAI will provide review feedback in the form of comments and, optionally, a vote.
You can continue to ask the AI Chat by @{gerritUserName} or @{gerritEmailAddress} (provided that `gerritEmailAddress` is in
the form "gerritUserName@<any_email_domain>") in the comments to further guide it in generating more targeted review
comments.
Reviews can be also triggered by directing a comment with the `/review` command which will be interpretted and sent on by
the plugin.

## Getting Started

1. **Build:** Requires JDK 11 or higher, Maven 3.0 or higher.

   ```bash
   mvn -U clean package
    ```

   If the user needs to disable test just run
   ```bash
   mvn -U -DskipTests=true clean package
   ```

2. **Install:** Upload the compiled jar file to the `$gerrit_site/plugins` directory.

3. **Configure:** First, you need to create an AI Code Review user in Gerrit.
   Then, set up the basic parameters in your `$gerrit_site/etc/gerrit.config` file under the section

   `[plugin "ai-code-review"]`:

- `aiToken`: Authentication token, for aiType selected (Default: chatGPT bearer token).
- `gerritUserName`: Gerrit username of AI Code Review user.
- `globalEnable`: Default value is false. The plugin will only review specified repositories. If set to true, the plugin
   will by default review all pull requests.

   For enhanced security, consider storing sensitive information like aiToken in a secure location
   or file. Detailed instructions on how to do this will be provided later in this document.

4. **Verify:** After restarting Gerrit, you can see the following information in Gerrit's logs:

   ```bash
   INFO com.google.gerrit.server.plugins.PluginLoader : Loaded plugin ai-code-review, version ...
   ```

   You can also check the status of the ai-code-review on Gerrit's plugin page as Enabled.

## Setup of a local ollama AI service.

If you wish to test a local installation of 'Ollama' llm, then you can follow the instructions on the 
ollama site directly, or the [official docker image](https://hub.docker.com/r/ollama/ollama) instructions.
Using the docker instructions allows you to start various different models, and you can start and stop the
image as much as you need to and the manifest data is associated with the container, so only when it is finally
deleted with it remove the volume associated with that image.
This allows you to clean up all the associated test images very easily with one command.

``` docker run -d -v ollama:/root/.ollama -p 11434:11434 --name ollama ollama/ollama ```

You can then attach to this running ollama service and run any model/manifest you wish.

``` docker exec -it ollama ollama run qwen2.5-coder ```




## Usage Examples

### Auto review on Patch Set submission

In the following example, a Patch Set receives a score of "-1" indicating a recommendation.

![Example of Vote](images/chatgpt_vote.png?raw=true)

**NOTE**: Voting is disabled by default. To use this feature, it needs to be activated either across all projects or on
a per-project basis via the `enabledVoting` configuration option, as described below.

### AI Code Review Score Adjustment Following User Interaction

In the example below, the AI Chat initially posits a potential unintended behavior in the code, assigning a "-1" score.
Upon receiving clarification, it resets the score to "0".

![Example of Dialogue](images/chatgpt_changed_mind.png?raw=true)

More examples of ChatGPT's use within code reviews and inline discussions based on the origin ChatGPT
version of this plugin are available at
https://wiki.amarulasolutions.com/opensource/products/chatgpt-gerrit.html

## Configuration Parameters

You have the option to establish global settings, or independently configure specific projects. If you choose
independent configuration, the corresponding project settings will override the global parameters.

### Global Configuration

To configure these parameters, you need to modify your Gerrit configuration file (`gerrit.config`). The file format is
as follows:

```
[plugin "ai-code-review"]
    # Required parameters
    aiToken = {aiToken}
    ...

    # Optional parameters
    aiType = {aiType}
    aiModel = {aiModel}
    aiSystemPrompt = {aiSystemPrompt}
    ...
```

Note aiType is only optional as by default the system will assume an aiType of chatGPT
so as to maintain compatibility with the previous chat-gpt version of the plugin.
If you require a different service, update the optional parameters such as `aiType`.

### Example Configuration for OLLAMA

```
[plugin "ai-code-review"]
    # Required parameters
    aiType = OLLAMA
    aiModel = qwen2.5-coder
    aiDomain = http://localhost:11434/
    ...
```

#### Secure Configuration

It is highly recommended to store sensitive information such as `aiToken` in the `secure.config`
file. Please edit the file at $gerrit_site/etc/`secure.config` and include the following details:

```
[plugin "ai-code-review"]
    aiToken = {aiToken}
```

If you wish to encrypt the information within the `secure.config` file, you can refer
to: https://gerrit.googlesource.com/plugins/secure-config

### Project Configuration

To add the following content, please edit the `project.config` file in `refs/meta/config`:

```
[plugin "ai-code-review"]
    # Required parameters
    gerritUserName = {gerritUserName}
    ...

    # Optional parameters
    aiModel = {aiModel}
    aiSystemPrompt = {aiSystemPrompt}
    ...
```

#### Secure Configuration

Please ensure **strict control over the access permissions of `refs/meta/config`** since sensitive information such as
`aiToken` is configured in the `project.config` file within `refs/meta/config`.

## Interaction mode

Each request to the AI backend includes all the contextual information and instructions necessary, utilizing the
**Chat Completion** API calls (the former *Stateless* mode).

> **Note:** The *Stateful* mode, based on the OpenAI Assistants API, has been removed from version 3.14.0 because that
> API is deprecated. Configurations that still contain `aiMode = stateful` keep working: a warning is logged and the
> plugin runs as before in Stateless mode. The `forceCreateAssistant` option is ignored.

### Multiple AI providers

By default the connection to the AI backend is described by the flat `aiType`, `aiDomain`, `aiToken`... keys of the
`[plugin "ai-code-review"]` section (a single provider). To use several providers, e.g. ChatGPT and a local Ollama,
define them in the separate file `$gerrit_site/etc/ai-code-review.config`, one `[provider "<name>"]` subsection each
(`gerrit.config` cannot hold subsections inside the plugin section):

```
[provider "openai"]
    type = CHATGPT
    token = sk-...
    models = gpt-4o, gpt-4o-mini
[provider "local"]
    type = OLLAMA
    domain = http://ollama:11434
    models = qwen2.5-coder, llama3
[provider "gateway"]
    type = GENERIC
    domain = https://llm.example.com
    chatEndpoint = /api/chat
    authHeaderName = X-Api-Key
    token = ...
    models = my-model
```

- `type`: `CHATGPT` (default), `OLLAMA`, `AZUREOPENAI` or `GENERIC`, as the `aiType` option.
- `domain`, `token`, `chatEndpoint`, `authHeaderName`: as `aiDomain`, `aiToken`, `aiChatEndpoint` and
`aiAuthHeaderName`. `domain` is mandatory for `OLLAMA`; `token` is required by the types that authenticate.
- `models`: the models of the provider that users can select in the Review Agent chat panel (comma-separated, the key
may be repeated). When omitted, the default model of the type is offered.
- `modelEfforts`: the reasoning effort (`reasoning_effort` of the request) of the models, as comma-separated
`model=effort` items, e.g. `modelEfforts = gpt-5=high, gpt-5-mini=low`. The values are `none`, `minimal`, `low`,
`medium`, `high` and `xhigh` (the ones a model accepts depend on the model). It applies to the reviews and to the
Review Agent chat panel. A model without an item is requested without `reasoning_effort`; invalid items are ignored
with a warning in the log. With the flat keys, `aiReasoningEffort` sets the effort of `aiModel`.

In the `[plugin "ai-code-review"]` section of `gerrit.config` or of the `project.config`:

- `aiProvider`: the provider used by the automatic reviews and by the replies to comments. When not set, the first
provider by name is used. `aiModel` selects its model (default: the first model of the provider).
- `aiProviders`: comma-separated names of the providers offered by the chat panel (default: all of them), e.g. to
restrict a project. These are the names of the `[provider "<name>"]` subsections, which are case-sensitive: not the
`type` (`OLLAMA`...). Names that match no provider are ignored.

The chat panel lists the models as `<provider>/<model>`; only the listed ones are accepted by the chat endpoint.

Where each setting is read from:

| Settings | File |
|---|---|
| `[provider "<name>"]`: `type`, `domain`, `token`, `chatEndpoint`, `authHeaderName`, `models` | `etc/ai-code-review.config` (and `etc/ai-code-review.secure.config`) |
| `[plugin "ai-code-review"]`: `aiProvider`, `aiProviders`, `aiModel` and all the other options of this document | `etc/gerrit.config`, the `project.config` of the project, and the `ai-code-review.config` of the project (see below) |

The `[plugin "ai-code-review"]` section of the `ai-code-review.config` file in `refs/meta/config` of a project is read
too, with the same keys as in `project.config`. It takes precedence over `project.config` (and over `gerrit.config`),
key by key, and it is inherited from the parent projects (a project overrides the keys of its parents). The
`project.config` of a project is not inherited. A `[plugin "ai-code-review"]` section written in
`etc/ai-code-review.config` of the site is **not** read.

**Notes**:

- Once a provider is defined, the flat `aiType`, `aiDomain`, `aiToken`, `aiChatEndpoint` and `aiAuthHeaderName` keys are
ignored, and `aiModels` is replaced by the `models` of the providers. Without any provider the plugin works as before.
- Tokens can be kept out of `ai-code-review.config`: put them in `$gerrit_site/etc/ai-code-review.secure.config`
(same format, e.g. `[provider "openai"]` with `token = sk-...`), which Gerrit reads in addition and takes precedence.
Restrict the permissions of these files (e.g. `chmod 600`) and do not put tokens in the `project.config`.
- Gerrit reads these files once: restart Gerrit after changing them.

### Optional Parameters

- `aiModel`: The default model is `gpt-4o`. You can also configure it to `gpt-3.5-turbo` or `gpt-4-turbo`.
- `aiModels`: Comma-separated list of additional models that users can choose from in the model selector of the
Gerrit Review Agent chat panel (e.g. `gpt-4o-mini,gpt-4-turbo`). `aiModel` is always available and is the default.
Only the listed models are accepted by the chat endpoint.
- `aiChatSystemPrompt`: System prompt used by the Gerrit Review Agent chat panel. It is independent of
`aiSystemPrompt`, which only applies to the automatic reviews and to the replies to comments. The default is
"You are a helpful code review assistant inside Gerrit. Answer the user's question about the change below. Be
concise and concrete.". To get the answers in another language, add it to the prompt, e.g.
`aiChatSystemPrompt = "You are a helpful code review assistant inside Gerrit. Answer in Japanese."`.
- `aiEmptyReviewMessage`: The message posted, after "SYSTEM MESSAGE:", when a review has nothing to show (no comment,
  or all of them filtered out). Default: `No comments for this Change Set`. The message is never part of the
  history sent to the AI, as well as the default one and the one of the previous versions
  (`No update to show for this Change Set`).
- `aiDomain`: The default if not specified is the ChatGPT domain `https://api.openai.com`.
This correlates with the `aiType` field which defaults to CHATGPT if not specified.
- `aiSystemPrompt`: You can modify the default system prompt ("Act as a PatchSet Reviewer") to your preferred prompt.
- `aiReviewTemperature`: Specifies the temperature setting for ChatGPT when reviewing a Patch Set, with a default
  setting of 0.2. Higher values like 0.8 will make the output more random, while lower values like 0.2 will make it more
  focused and deterministic.
- `aiCommentTemperature`: Specifies the temperature setting for ChatGPT when replying to a comment, with a default
  setting of 1.0.
- `aiReviewPatchSet`: Set to true by default. When switched to false, it disables the automatic review of Patch Sets as
  they are created or updated.
- `aiReviewCommitMessages`: The default value is true. When enabled, this option also verifies if the commit message
  matches with the content of the Change Set.
- `gptFullFileReview`: Enabled by default. Activating this option sends both unchanged lines and changes to ChatGPT for
  review, offering additional context information. Deactivating it (set to false) results in only the changed lines
  being submitted for review.
- `aiStreamOutput`: The default value is false. Whether the answers of the Gerrit Review Agent chat panel are
  displayed while the AI produces them (with a reverse proxy in front of Gerrit, response buffering must be disabled
  for it to show). It does not apply to the reviews (automatic ones, `/review`, `/review_last`), which are always
  requested without streaming and processed once complete.
- `aiType`: Allows the selection of different ai chat services the current list is ChatGPT, Ollama, AzureOpenAI and Generic.
    For compatibility the default is ChatGPT when not specified.  Note: Gemeric is used to allow the specification of new
    uri endpoints, and different authorization headers to allow new service testing more quickly.
  - `aiAuthHeaderName`: When using the GENERIC aiType, you can specify any authorization header, which can allow you to test
non bearer token authorization e.g. api-key used for AZUREOpenAI.
  - `aiChatEndpoint`: When using the GENERIC aiType, you can specify any endpoint you wish
  to test a different ai service, or new API.  e.g. /api/someapi.  Although it is best
  to ensure the API is compatible with the openAPI specification or additional response parsing will be
  needed to correctly read the data into the new API data structures. 
- `maxReviewLines`: The default value is 1000. This sets a limit on the number of lines of code included in the review.
- `maxReviewFileSize`: Set with a default value of 10000, this parameter establishes a cap on the file size that can be
  included in reviews.
- `enabledUsers`: By default, every user is enabled to have their Patch Sets and comments reviewed. To limit review
  capabilities to specific users, list their usernames in this setting, separated by commas.
- `disabledUsers`: Functions oppositely to enabledUsers.
- `enabledGroups`: By default, all groups are permitted to have their Patch Sets and comments reviewed. To restrict
  review access to certain groups, specify their names in this setting, separating them with commas.
- `disabledGroups`: Operates in reverse to `enabledGroups`, excluding specified groups from reviews.
- `enabledTopicFilter`: Specifies a list of keywords that trigger ChatGPT reviews based on the topic of the Patch Set.
  When this setting is active, only Patch Sets and their associated comments containing at least one of these keywords
  in the topic are reviewed.
- `disabledTopicFilter`: Works in contrast to enabledTopicFilter, excluding Patch Sets and comments from review if their
  topics contain specified keywords.
- `enabledFileExtensions`: This limits the reviewed files to the given types. Default file extensions are ".py, .java,
  .js, .ts, .html, .css, .cs, .cpp, .c, .h, .php, .rb, .swift, .kt, .r, .jl, .go, .scala, .pl, .pm, .rs, .dart, .lua,
  .sh, .vb, .bat".
- `enabledVoting`: Initially disabled (false). If set to true, allows ChatGPT to cast a vote on each reviewed Patch Set
  by assigning a score.
  The vote is the lowest score of the comments that are posted, and of the repeated ones even if they are hidden (the
  issue is still there). The comments hidden by the filters below, as well as the conflicting and the irrelevant ones, are
  not taken into account. Note that, with `filterNegativeComments` active, positive comments are hidden, so a vote is
  positive only through `votingNoScoreVote`.
- `filterNegativeComments`: Activated by default (true), ensuring only negative review comments (scored below the
  `filterCommentsBelowScore` threshold outlined further) are displayed. Disabling this setting (false) will
  also show positive and neutral comments.
- `filterCommentsBelowScore`: With `filterNegativeComments` active, review comments with a score at or above this
  setting's value will not be shown (default is 0). Decimal scores returned by some models (e.g. `-0.2`) are
  compared as they are; the vote cast with `enabledVoting` is the lowest score, rounded to an integer.
- `filterRelevantComments`: This setting is enabled by default (true) to display only those review comments considered
  relevant by ChatGPT, which means they have a relevance index at or above the `filterCommentsRelevanceThreshold`
  specified below. Turning off this option (false) allows the display of comments ChatGPT marks as irrelevant.
- `filterCommentsRelevanceThreshold`: When `filterRelevantComments` is enabled, any review comment assigned a relevance
  score by ChatGPT below this threshold will not be shown. The default threshold is set at 0.6.
- `aiRelevanceRules`: This option allows customization of the rules ChatGPT uses to determine the relevance of a task.
- `patchSetCommentsAsResolved`: Initially set to false, this option leaves ChatGPT's Patch Set comments as unresolved,
  inviting further discussion. If activated, it marks ChatGPT's Patch Set comments as resolved.
- `autoResolveFixedComments`: Initially disabled (false). If set to true, when a Patch Set is reviewed, the unresolved
  inline comments that ChatGPT posted on an older Patch Set are resolved (with a "Done" reply) if the issue has been
  fixed. Only the comments whose code has been modified or removed since then are examined: for each of them, the AI is
  asked, with the comment and the changes made to the file, whether the issue is fixed, and the comment is resolved only
  if the answer is "FIXED". Conversely, a comment resolved this way is examined again when its file is modified in a
  later Patch Set: if the AI answers "REOPEN" (the changes bring the issue back), the comment is reopened with a
  "Reopened: the issue seems to be back" reply. The comments resolved by a person, or posted as resolved, are never
  reopened. Any doubt or failure leaves the comment as it is. At most 30 comments are examined per review; the model of
  the review is used, and one more request is sent for each examined comment. It does not apply to Patch Set comments
  nor to the replies to comments.
- `inlineCommentsAsResolved`: Initially set to false, this option leaves ChatGPT's inline comments as unresolved,
  inviting further discussion. If activated, it marks ChatGPT's inline comments as resolved.
- `votingMinScore`: The lowest possible score that can be given to a Patch Set (Default value: -1).
- `votingMaxScore`: The highest possible score that can be given to a Patch Set (Default value: +1).
- `votingNoScoreVote`: The vote cast when there is no score left to evaluate the Patch Set, for example when ChatGPT has
  no comment or all its comments are conflicting or not relevant enough (Default value: 0). Set it to `1` to give a
  positive vote ("LGTM") in this case. It is kept within `votingMinScore` and `votingMaxScore`, and is not used for the
  replies to comments, which do not cast a vote.
- `ignoreResolvedChatGptComments`: Determines if resolved comments from ChatGPT should be disregarded. The default
  setting is true, which means resolved ChatGPT comments are not used for generating new comments or identifying
  duplicate content. If set to false, resolved ChatGPT comments are factored into these processes.
- `ignoreOutdatedInlineComments`: Determines if inline comments made on non-latest Patch Sets should be disregarded. By
  default, this is set to false, meaning all inline comments are used for generating new responses and identifying
  repetitions. If enabled (true), inline comments from previous Patch Sets are excluded from these considerations.
- `enableMessageDebugging`: This setting controls the activation of debugging functionalities through messages (default
value is false). When set to true, it enables commands and options like `--debug` for users as well as the Dynamic
Configuration commands.
- `aiUsePositiveSeed`: Only generate positive seeds, this is needed for some models, f.i Mistral. Defaults to false.

  **NOTE**: This option may increase OpenAI API usage and should be used for **testing or debugging purposes only**.

#### Optional Parameters for Global Configuration only

- `globalEnable`: Set to false by default, meaning the plugin will review only designated repositories. If enabled, the
  plugin will automatically review all pull requests by default (not recommended in production environments).
- `enabledProjects`: The default value is an empty string. If globalEnable is set to false, the plugin will only run in
  the repositories specified here. The value should be a comma-separated list of repository names, for example:
  "project1,project2,project3".

#### Optional Parameters for Project Configuration only

- `isEnabled`: The default is false. If set to true, the plugin will review the Patch Set of this project.

## Commands

### Review Commands

Reviewing a Change Set or the last Patch Set can occur automatically upon submission or be manually triggered using the
commands outlined in this section.

#### Basic Syntax
- `/review`: when used in a comment directed at ChatGPT on any Change Set, triggers a review of the full Change Set. A
  vote is cast on the Change Set if the voting feature is enabled and the ChatGPT Gerrit user is authorized to vote on
  it.
- `/review_last`: when used in a comment directed at ChatGPT on any Change Set, triggers a review of the last Patch Set
  of the Change Set. Unlike `/review`, this command does not result in casting or updating votes.

If the request to the AI server fails (after the retries), nothing can be reviewed: for a review requested with one of
these two commands, a comment `SYSTEM MESSAGE: The AI server did not respond` (or `The request to the AI server failed`
for the other errors) is posted on the Change, with no vote. The details are in the Gerrit log. The reviews started
automatically do not post it.

#### Command Options

- `--filter=[true/false]`: Controls the filtering of duplicate, conflicting and irrelevant comments, defaulting to
  "true" to apply filters.
- `--debug`: When paired with `/review` or `/review_last` commands, this option displays useful debug information in
  each ChatGPT reply, showing all replies as though the filter setting were disabled.

  **NOTE**: The usage of `--debug` option is disabled by default. To enable it, `enableMessageDebugging` setting must be
  set to true.
- `--model=<id>`: Uses the given model for this review only, instead of `aiModel`. The id must be one of the models
  offered by the Review Agent chat panel (`aiModels`, or `<provider>/<model>` with the providers of
  `ai-code-review.config`); the provider of the model is used too. An unknown id is ignored (a warning is logged) and the
  configured model is used. Example: `@<gerritUserName> /review --model=<provider>/<model>`.

#### Commands from the Review Agent chat panel

The commands `/review`, `/review_last` (with the `--filter` and `--debug` options) and `/directive <DIRECTIVE_CONTENT>`
can be typed in the Gerrit Review Agent chat panel (a leading `@<gerritUserName>` is accepted too); the splash page also
offers "Review this change" and "Review the last patch set" cards. The model selected in the panel is passed to `/review`
and `/review_last` as `--model=`, so that the review uses it. As with the comments, `/review_last` does not cast a vote.
In a project where the reviews are not enabled (`globalEnable`, `enabledProjects` or `isEnabled`), the buttons of the commands
are not offered by the panel, and the commands typed in it are refused with an error message instead of being posted; the
questions and the prompt buttons are not concerned.
The plugin posts the command as a Patch Set comment addressed to the ChatGPT Gerrit user, on behalf of the user of the
panel, exactly as if it had been typed in the reply box: the comment is visible on the change, and the review is then
handled as described above, its result being posted as comments of the change (not in the panel). Any other text typed in
the panel is a question for the AI (see `aiChatSystemPrompt`).

### Prompt buttons of the chat panel

Prompts that are often asked can be offered as buttons on the start page of the Review Agent chat panel. They are
defined in `[prompt "<id>"]` subsections of `etc/ai-code-review.config`, and of an `ai-code-review.config` file in
`refs/meta/config` of a project (the prompts of the parent projects are inherited; a prompt with the same id replaces
the inherited one, and a prompt of a project without `text` removes it):

```
[prompt "security"]
    title = Security check
    text = Review this change for security problems only.
```

- `title`: the name of the button (default: the id).
- `text`: the prompt. A line break can be written as `\n`.

Each prompt is a button on the start page of the panel (chat icon): it sends the prompt at once, as a question about
the change (to the model selected in the panel). The commands (`/review`, `/review_last`) have the terminal icon and a
`(command)` label, to tell them from the prompts. The changes of the configuration of a project are shown when the
panel is opened again.

The info icon (`Capability details`) beside a button shows the command or the prompt text in a dialog; the plugin adds
a copy icon (the one used for the commit hash and the like) to it, which copies the text to the clipboard (the browser needs a secure context: `localhost` or
HTTPS).
For the commands the dialog shows the comment that is posted, with the selected model, for example `@<gerritUserName> /review
--model=<provider>/<model>`. When the dialog is opened it shows the model selected in the panel, which is also the one used when the button is clicked.

The `ai-code-review.config` file of a project can be edited from the page of the repository: the `Edit AI Code Review
Config` button of the `Commands` tab (`Browse` > `Repositories` > the project) works as `Edit Repo
Config` does for `project.config`: it creates a work-in-progress change on `refs/meta/config` and opens the editor on
the file (created if it does not exist yet), then the modifications are sent for review. It
needs the permission to push for review on `refs/meta/config`. The `etc/ai-code-review.config` file of the site, which
contains the tokens, cannot be edited from the UI.

### Directives

Directives are mandatory instructions written in plain English that ChatGPT must adhere to during its reviews. They can
be specified using the following command.

#### Basic Syntax
`/directive <DIRECTIVE_CONTENT>`: This command, when included in a comment with a subsequent directive description
"<DIRECTIVE_CONTENT>", specifies a directive that ChatGPT must adhere to.

### Dynamic Configuration

You can now dynamically alter the plugin configuration via messages sent to the ChatGPT user, primarily for testing and
debugging purposes. This feature becomes available when the `enableMessageDebugging` configuration setting is enabled.

#### Basic Syntax
- `/configure` displays the current settings and their dynamically modified values in a response message.
- `/configure --<CONFIG_KEY_1>=<CONFIG_VALUE_1> [... --<CONFIG_KEY_N>=<CONFIG_VALUE_N>]` assigns new values to one or
  more configuration keys.

  **NOTE**: Values that include spaces, such as `aiSystemPrompt`, must be enclosed in double quotes.

#### Command Options

The `reset` option can be employed to restore modified settings to their original defaults. Its usage is detailed below:
- `/configure --reset` restores all modified settings to their default values.
- `/configure --reset --<CONFIG_KEY_1> [... --<CONFIG_KEY_N>]` specifically restores the indicated key(s) to their
  default values.

## Testing

- You can run the unit tests in the project to familiarize yourself with the plugin's source code.
- If you want to individually test the Gerrit API or the ChatGPT API, you can refer to the test cases in
  CodeReviewPluginIT.

## License

Apache License 2.0
