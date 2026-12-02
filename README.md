# Call_VarsAI14

**Synthetic AI — a VR engine project.**

## What it does

- **AIEquationEngine** — solves equations, including the Pythagorean
  triangle layer (a = 3, b = 4 gives hypotenuse 5 and perimeter 12)
- **VREngine, VRDevice, VRRenderer, VRInput** — the VR layer
- **AIEngine, Orchestrator, Memory, Loop, Rasterizer, MathTypes, Math3D**
  — the supporting systems

Run it and it initializes the Call_Vars engine, loads the triangle
layer, and prints the final result (perimeter): 12.

## Voice and agent chat

Every copy of the program can now run as an **agent** that talks with
other agents and with you, by text and by voice.

- **AgentLink** — agents connect over TCP and chat; any number can join.
- **AudioIO** — a live two-way voice line (mic in, speaker out, 16 kHz).
- **Speech** — spoken responses and voice commands, using Windows' built-in
  speech engine (no install or key).
- **AIServiceAgent** — answers from any OpenAI-compatible AI service.
- **VoiceAgent** — ties it together, and lets agents ask each other to
  solve equations with the AIEquationEngine.

Start two agents (same PC or across a network):

```
Call_VarsAI14.exe --agent Alpha --listen 5050
Call_VarsAI14.exe --agent Beta --connect 127.0.0.1:5050
```

In Alpha type `/auto on`, then in Beta type `@Alpha solve perimeter a=3 b=4`.
Alpha answers `@Beta perimeter = 12` and reads it aloud.

| Command | What it does |
| --- | --- |
| `<text>` | send a message to every connected agent |
| `@Name <text>` | address one agent (it answers when `/auto on`) |
| `/ai <text>` | ask the AI service; the answer is spoken and shared |
| `/talk` | speak a phrase; it's sent as a message |
| `/ask` | speak a question; hear this agent's spoken answer |
| `/voice` | start or stop the live voice line |
| `/solve perimeter a=3 b=4` | solve with the equation engine |
| `/auto on\|off`, `/speak on\|off` | auto-answer, read messages aloud |
| `/connect host:port`, `/peers`, `/quit` | |

To let agents answer anything, set an AI service key before starting:

```
set CALLVARS_AI_KEY=your-key
set CALLVARS_AI_URL=https://api.openai.com/v1/chat/completions   (optional)
set CALLVARS_AI_MODEL=gpt-4o-mini                                (optional)
```

Any OpenAI-compatible endpoint works (OpenAI, Azure OpenAI, OpenRouter,
a local Ollama at `http://localhost:11434/v1/chat/completions`).

## Build and run

With Visual Studio, open the solution and build Debug x64. The exe
lands at `x64/Debug/Call_VarsAI14.exe`.

## Continuous integration

`.github/workflows/build-and-test.yml` builds Debug x64 with MSBuild and
runs the exe, failing unless it exits 0 and prints
"Final Result (perimeter): 12". It then runs `--selftest`, which has two
agents exchange messages and an audio frame over a real connection, with
no mic, speaker or key needed. It also runs daily at 06:00 UTC.
