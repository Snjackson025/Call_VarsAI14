#pragma once
// Headless check of agent chat, the audio channel and response logic.
// Needs no mic, speaker or API key, so it runs in CI. Returns 0 on pass.
int RunAgentSelfTest();
