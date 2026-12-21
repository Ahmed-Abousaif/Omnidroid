#pragma once

#include <string>

/* Minimal JSON helpers for the flat values exchanged over the host contract. */
namespace omnidroid::host {
std::string json_quote(const std::string &value);
bool json_bool(const std::string &json, bool fallback);
double json_number(const std::string &json, double fallback);
std::string json_string(const std::string &json);
/* Reads a member of a flat JSON object as raw JSON text ("" when absent). */
std::string json_member(const std::string &object, const std::string &name);
} // namespace omnidroid::host
