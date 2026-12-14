#include "keyboard.h"

#include "session.h"

#include "common/logging.h"
#include "common/string_util.h"
#include "core/hle/service/am/frontend/applet_software_keyboard_types.h"

#include <future>

namespace omnidroid::eden {

void HostKeyboard::InitializeKeyboard(bool is_inline, Core::Frontend::KeyboardInitializeParameters initialize_parameters,
    SubmitNormalCallback submit_normal_callback_, SubmitInlineCallback submit_inline_callback_) {
    if (is_inline)
        submit_inline_callback = std::move(submit_inline_callback_);
    else
        submit_normal_callback = std::move(submit_normal_callback_);
    parameters = std::move(initialize_parameters);
}

std::string HostKeyboard::request_json() const {
    const std::string title = Common::UTF16ToUTF8(parameters.header_text.empty() ? parameters.guide_text : parameters.header_text);
    const bool password = parameters.password_mode != Service::AM::Frontend::SwkbdPasswordMode::Disabled;
    // prohibitFlags bit 2 is single-line, matching every engine's keyboard dialog.
    const bool single_line = parameters.text_draw_type != Service::AM::Frontend::SwkbdTextDrawType::Box;
    return "{\"title\":" + json_quote(title) + ",\"message\":" + json_quote(Common::UTF16ToUTF8(parameters.sub_text))
        + ",\"initial\":" + json_quote(Common::UTF16ToUTF8(parameters.initial_text))
        + ",\"maxLength\":" + std::to_string(parameters.max_text_length ? parameters.max_text_length : 500)
        + ",\"password\":" + (password ? "true" : "false")
        + ",\"prohibitFlags\":" + (single_line ? "2" : "0") + "}";
}

void HostKeyboard::ShowNormalKeyboard() const {
    auto host = dialogs();
    if (!host) {
        submit_normal_callback(Service::AM::Frontend::SwkbdResult::Cancel, {}, true);
        return;
    }
    // The guest waits for the answer, as on hardware. Closing the session answers with a cancel.
    auto answer = std::make_shared<std::promise<std::pair<int32_t, std::string>>>();
    auto future = answer->get_future();
    const uint64_t token = host->open(OMNI_HOST_KEYBOARD, request_json(), [answer](int32_t status, const std::string &text) {
        answer->set_value({ status, text });
    });
    if (!token) {
        submit_normal_callback(Service::AM::Frontend::SwkbdResult::Cancel, {}, true);
        return;
    }
    const auto [status, text] = future.get();
    submit_normal_callback(status == 0 ? Service::AM::Frontend::SwkbdResult::Ok : Service::AM::Frontend::SwkbdResult::Cancel,
        Common::UTF8ToUTF16(text), true);
}

void HostKeyboard::ShowTextCheckDialog(Service::AM::Frontend::SwkbdTextCheckResult, std::u16string text_check_message) const {
    if (auto host = dialogs()) {
        host->open(OMNI_HOST_MESSAGE, "{\"message\":" + json_quote(Common::UTF16ToUTF8(text_check_message)) + ",\"buttons\":2}",
            [](int32_t, const std::string &) {});
    }
}

void HostKeyboard::ShowInlineKeyboard(Core::Frontend::InlineAppearParameters) const {
    auto host = dialogs();
    if (!host || inline_token)
        return;
    inline_token = host->open(OMNI_HOST_KEYBOARD, request_json(), [this](int32_t status, const std::string &text) {
        inline_token = 0;
        if (!submit_inline_callback)
            return;
        if (status == 0) {
            inline_text = Common::UTF8ToUTF16(text);
            submit_inline_callback(Service::AM::Frontend::SwkbdReplyType::ChangedString, inline_text,
                static_cast<s32>(inline_text.size()));
            submit_inline_callback(Service::AM::Frontend::SwkbdReplyType::DecidedEnter, inline_text,
                static_cast<s32>(inline_text.size()));
        } else {
            submit_inline_callback(Service::AM::Frontend::SwkbdReplyType::DecidedCancel, inline_text,
                static_cast<s32>(inline_text.size()));
        }
    });
}

void HostKeyboard::HideInlineKeyboard() const {
    if (inline_token) {
        if (auto host = dialogs())
            host->dismiss(inline_token);
        inline_token = 0;
    }
}

void HostKeyboard::InlineTextChanged(Core::Frontend::InlineTextParameters text_parameters) const {
    inline_text = text_parameters.input_text;
    if (submit_inline_callback)
        submit_inline_callback(Service::AM::Frontend::SwkbdReplyType::ChangedString, text_parameters.input_text,
            text_parameters.cursor_position);
}

void HostKeyboard::ExitKeyboard() const {
    HideInlineKeyboard();
}

} // namespace omnidroid::eden
