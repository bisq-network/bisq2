/*
 * This file is part of Bisq.
 *
 * Bisq is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * Bisq is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Bisq. If not, see <http://www.gnu.org/licenses/>.
 */

package bisq.desktop.main.content.mu_sig.offer.draft.amount_components.text_input;

import bisq.common.monetary.Fiat;
import bisq.common.monetary.Monetary;
import bisq.common.validation.NumberValidation;
import bisq.desktop.common.view.Controller;
import bisq.presentation.formatters.AmountFormatter;
import bisq.presentation.parser.AmountParser;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.scene.control.TextFormatter;
import javafx.util.StringConverter;
import javax.annotation.Nullable;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.fxmisc.easybind.EasyBind;
import org.fxmisc.easybind.Subscription;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

@Slf4j
public class MuSigAmountTextInputController implements Controller {
    private final MuSigAmountTextInputModel model;
    @Getter
    private final MuSigAmountTextInputView view;
    private final Set<Subscription> subscriptions = new HashSet<>();
    @Nullable
    private Consumer<Optional<Monetary>> userEditHandler;
    @Nullable
    private Consumer<Monetary> userCommitHandler;
    // The last parsed value of the current edit session; consumed by the commit (focus loss, Enter
    // or a set of the whole text). Programmatic amounts never populate it.
    private Optional<Monetary> pendingUserEdit = Optional.empty();
    // True from the first edit until it is committed or ends with a change of currency, also while
    // the text is empty or does not parse; protects the field from programmatic renders during the edit.
    private boolean editInProgress;
    private boolean userInputApplied = true;

    public MuSigAmountTextInputController(boolean isFixedAmount,
                                          boolean isLeftSideRangeAmount) {
        StringConverter<Monetary> stringConverter = new StringConverter<>() {
            @Override
            public String toString(Monetary amount) {
                String formatted = formatAmount(amount);
                model.getInputText().set(formatted);
                return formatted;
            }

            // JavaFX commits here on focus loss, on Enter and when the whole text is set (an
            // accessibility client, also without the focus), so the edit completes here too; on
            // focus loss the focus subscription has completed it before. The value to render is
            // the amount the domain settled on. An input the consumer could not apply renders no
            // amount.
            @Override
            public Monetary fromString(String inputText) {
                model.getInputText().set(inputText);
                commitPendingUserEdit();
                return userInputApplied ? model.getAmount().get() : null;
            }
        };

        TextFormatter<Monetary> textFormatter = new TextFormatter<>(stringConverter,
                null,
                change -> {
                    // The filter only rejects invalid characters; the text listener applies the edit.
                    // Caret moves and selections also pass through the filter.
                    if (!change.isContentChange()) {
                        return change;
                    }
                    // Check if added string is valid. Can be a number or the local specific decimal separator.
                    // change.getText() is freshly added string
                    String changeText = change.getText();
                    if (!changeText.isEmpty() && !NumberValidation.isValidNumberInputToken(changeText)) {
                        return null;
                    }
                    return change;
                });

        model = new MuSigAmountTextInputModel(textFormatter, isFixedAmount, isLeftSideRangeAmount);
        view = new MuSigAmountTextInputView(model, this);
    }


    /* --------------------------------------------------------------------- */
    // Lifecycle
    /* --------------------------------------------------------------------- */

    @Override
    public void onActivate() {
        subscriptions.add(EasyBind.subscribe(model.getFocusedProperty(), focused -> {
            if (!focused) {
                // The commit hands the domain the completed edit and reads its answer back through
                // setAmount before the field is re-rendered from it.
                commitPendingUserEdit();
                if (userInputApplied) {
                    renderAuthoritativeAmount();
                } else {
                    showNoAmount();
                }
            }
        }));
        subscriptions.add(EasyBind.subscribe(model.getAmount(), amount -> {
            if (amount != null) {
                String code = amount.getCode();
                boolean currencyChanged = !code.equals(model.getCode().get());
                if (currencyChanged) {
                    // Text typed in the previous currency says nothing about this amount.
                    pendingUserEdit = Optional.empty();
                    editInProgress = false;
                }
                model.getCode().set(code);

                boolean wasEditable = model.getEditable().get();
                model.getEditable().set(true);
                // Only an edit in progress is protected from the render. The focus alone is not
                // the criterion: a field that just gained the focus already reports it while the
                // other endpoint's commit is still updating this one, and it must show that value.
                if (userInputApplied && (!editInProgress || !wasEditable)) {
                    model.getTextFormatter().setValue(amount);
                    if (currencyChanged) {
                        model.getUndoHistoryResets().set(model.getUndoHistoryResets().get() + 1);
                    }
                }
            } else {
                // An empty domain state (e.g. the selected market has no price yet) clears and
                // disables the field; keeping the previous market's values would display them
                // as if they belonged to the new market, and text typed without a currency code
                // cannot be parsed, so a buffered edit would diverge from the domain.
                model.getCode().set("");
                model.getEditable().set(false);
                model.getTextFormatter().setValue(null);
                pendingUserEdit = Optional.empty();
                editInProgress = false;
            }
        }));
    }

    @Override
    public void onDeactivate() {
        subscriptions.forEach(Subscription::unsubscribe);
        subscriptions.clear();
        pendingUserEdit = Optional.empty();
        editInProgress = false;
    }


    /* --------------------------------------------------------------------- */
    // Public API
    /* --------------------------------------------------------------------- */

    public void setAmount(Monetary value) {
        model.getAmount().set(value);
    }

    // Origin separation: the handler fires only for text the user changed (typed, pasted, undone,
    // redone, taken back with Escape or set by an accessibility client) - never for a render of
    // a programmatic setAmount(). An empty or unparsable text emits an empty Optional.
    // It is an event, not a state property: retyping the value that is already stored emits
    // even though the amount property does not change, and registering delivers nothing.
    public void setUserEditHandler(@Nullable Consumer<Optional<Monetary>> handler) {
        userEditHandler = handler;
    }

    // The completed edit: fires once when the focus leaves the field, on Enter or when the whole
    // text is set, with the last value that parsed. A field left empty, an edit from before a
    // deactivation, or an edit ended by a change of currency commits nothing.
    public void setUserCommitHandler(@Nullable Consumer<Monetary> handler) {
        userCommitHandler = handler;
    }

    // A consumer that keeps its previous amount when an input cannot be applied (e.g. a cleared
    // field) reports false here; the field then shows no amount instead of one the consumer does
    // not use. When it reports true again, the field shows the current amount, also when the
    // amount itself did not change (an equal value publishes no new amount). An edit in progress
    // is left alone in both directions.
    public void setUserInputApplied(boolean applied) {
        boolean wasApplied = userInputApplied;
        userInputApplied = applied;
        if (editInProgress || applied == wasApplied) {
            return;
        }
        Monetary amount = model.getAmount().get();
        if (!applied) {
            showNoAmount();
        } else if (amount != null) {
            model.getTextFormatter().setValue(null);
            model.getTextFormatter().setValue(amount);
        }
    }

    public void setSumOfNumChars(int value) {
        model.getSumOfNumChars().set(value);
    }

    public void setAmountFieldWidth(double value) {
        model.getAmountFieldWidth().set(value);
    }

    public void setDashFieldWidth(double value) {
        model.getDashFieldWidth().set(value);
    }

    public ReadOnlyObjectProperty<Monetary> amountProperty() {
        return model.getAmount();
    }

    public ReadOnlyStringProperty inputTextProperty() {
        return model.getInputText();
    }

    public ReadOnlyBooleanProperty focusedProperty() {
        return model.getFocusedProperty();
    }


    /* --------------------------------------------------------------------- */
    // UI handlers
    /* --------------------------------------------------------------------- */

    // Every text change which is not a render is an edit, whichever way it was made: typed or
    // pasted, undone or redone, or set by an accessibility client. Undo and redo do not pass the
    // filter of the formatter. A render is recognized by the text the converter recorded. Escape
    // renders the formatter's amount over an edit in progress, which takes the edit back.
    void onTextChanged(String text) {
        boolean rendered = text.equals(model.getInputText().get());
        if (!rendered || editInProgress) {
            parseAndApplyAmount(text);
        }
    }


    /* --------------------------------------------------------------------- */
    // Private
    /* --------------------------------------------------------------------- */

    // The commit on focus loss hands the formatter the authoritative amount, but the formatter
    // only re-renders when its value changes: the same instance handed back after a clamp leaves
    // the typed text standing. Re-render through the formatter, which never reaches the
    // user-edit path.
    private void renderAuthoritativeAmount() {
        Monetary amount = model.getAmount().get();
        if (amount != null && !formatAmount(amount).equals(model.getInputText().get())) {
            model.getTextFormatter().setValue(null);
            model.getTextFormatter().setValue(amount);
        }
    }

    // Setting the formatter to null renders an empty field only when its value changes; text typed
    // after an earlier empty render needs the round trip through the current amount.
    private void showNoAmount() {
        TextFormatter<Monetary> textFormatter = model.getTextFormatter();
        Monetary amount = model.getAmount().get();
        if (textFormatter.getValue() == null && amount != null) {
            textFormatter.setValue(amount);
        }
        textFormatter.setValue(null);
    }

    private String formatAmount(Monetary amount) {
        if (amount != null) {
            // XMR has precision of 12, but we only show 8 decimal places
            int precision = amount instanceof Fiat ? amount.getLowPrecision() : 8;
            return AmountFormatter.formatAmount(amount, precision);
        } else {
            return "";
        }
    }

    // Text which shows the formatter's amount again (Escape, undo) stands for that amount, which
    // can have more decimal places than the text.
    private Monetary parse(String inputText) {
        Monetary renderedAmount = model.getTextFormatter().getValue();
        if (renderedAmount != null && inputText.equals(formatAmount(renderedAmount))) {
            return renderedAmount;
        }
        return AmountParser.parse(inputText, model.getCode().get());
    }

    private void parseAndApplyAmount(String inputText) {
        // The raw text is recorded whether or not it parses, so the focus-loss render compares
        // against what the field really shows (an emptied field must be re-rendered too).
        model.getInputText().set(inputText);
        editInProgress = true;
        try {
            Monetary amount = parse(inputText);
            pendingUserEdit = Optional.of(amount);
            model.getAmount().set(amount);
            if (userEditHandler != null) {
                userEditHandler.accept(Optional.of(amount));
            }
        } catch (Exception ignore) {
            pendingUserEdit = Optional.empty();
            if (userEditHandler != null) {
                userEditHandler.accept(Optional.empty());
            }
        }
    }

    private void commitPendingUserEdit() {
        Optional<Monetary> userEdit = pendingUserEdit;
        pendingUserEdit = Optional.empty();
        editInProgress = false;
        if (userCommitHandler != null) {
            userEdit.ifPresent(userCommitHandler);
        }
    }
}
