#pragma once

#include <string>

#include "core/frontend/applets/software_keyboard.h"

namespace omnidroid::eden {

/* Eden's software keyboard applet on the shared KEYBOARD guest dialog.
 * Behaviour follows Eden's Android keyboard: normal requests block the guest
 * until the user answers; inline requests submit the whole text on Done. */
class HostKeyboard final : public Core::Frontend::SoftwareKeyboardApplet {
public:
    ~HostKeyboard() override = default;

    void Close() const override { ExitKeyboard(); }
    void InitializeKeyboard(bool is_inline, Core::Frontend::KeyboardInitializeParameters initialize_parameters,
        SubmitNormalCallback submit_normal_callback_, SubmitInlineCallback submit_inline_callback_) override;
    void ShowNormalKeyboard() const override;
    void ShowTextCheckDialog(Service::AM::Frontend::SwkbdTextCheckResult text_check_result,
        std::u16string text_check_message) const override;
    void ShowInlineKeyboard(Core::Frontend::InlineAppearParameters appear_parameters) const override;
    void HideInlineKeyboard() const override;
    void InlineTextChanged(Core::Frontend::InlineTextParameters text_parameters) const override;
    void ExitKeyboard() const override;

private:
    std::string request_json() const;

    Core::Frontend::KeyboardInitializeParameters parameters{};
    mutable SubmitNormalCallback submit_normal_callback;
    mutable SubmitInlineCallback submit_inline_callback;
    mutable std::u16string inline_text;
    mutable uint64_t inline_token = 0;
};

} // namespace omnidroid::eden
