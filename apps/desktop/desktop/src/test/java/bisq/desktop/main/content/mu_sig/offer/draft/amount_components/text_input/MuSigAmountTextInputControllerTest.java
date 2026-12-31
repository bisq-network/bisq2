/*
 * This file is part of Bisq.
 *
 * Bisq is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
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

import bisq.common.locale.LocaleRepository;
import bisq.common.monetary.Coin;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.Monetary;
import bisq.desktop.testutil.DesktopUiTest;
import javafx.scene.AccessibleAction;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DesktopUiTest
class MuSigAmountTextInputControllerTest {
    private final List<Optional<Monetary>> userEdits = new ArrayList<>();
    private final List<Monetary> userCommits = new ArrayList<>();
    private final List<String> textAtCommit = new ArrayList<>();
    private MuSigAmountTextInputController controller;
    private TextField textField;
    private Button otherFocusTarget;
    private VBox root;
    private Locale defaultLocale;

    @Start
    void start(Stage stage) {
        defaultLocale = LocaleRepository.getDefaultLocale();
        LocaleRepository.setDefaultLocale(Locale.US);

        controller = new MuSigAmountTextInputController(true, false);
        controller.setUserEditHandler(userEdits::add);
        otherFocusTarget = new Button("elsewhere");
        root = new VBox(controller.getView().getRoot(), otherFocusTarget);
        stage.setScene(new Scene(root, 640, 480));
        stage.show();
        stage.toFront();
        textField = (TextField) controller.getView().getRoot().lookup(".text-field");
    }

    @AfterEach
    void tearDown() {
        LocaleRepository.setDefaultLocale(defaultLocale);
    }

    @Test
    void caretMovesAndProgrammaticSelectionNeverCommitAnAmount(FxRobot robot) {
        // 100.1234 renders as 100.12; a selection-only change must not feed that rounded text back.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(100.1234, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("100.12");
        userEdits.clear();

        robot.interact(() -> {
            textField.positionCaret(1);
            textField.selectRange(0, 3);
            textField.selectRange(textField.getLength(), textField.getLength());
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userEdits).as("selection changes are not user edits").isEmpty();
        assertThat(controller.amountProperty().get().getValue())
                .as("the domain amount keeps its full precision")
                .isEqualTo(Fiat.fromFaceValue(100.1234, "USD").getValue());
    }

    @Test
    void blurRendersTheAuthoritativeAmountEvenWhenTheDomainInstanceIsUnchanged(FxRobot robot) {
        // 400 is the maximum and already rendered. Typing 500 is clamped back to the very same
        // 400 instance, so the formatter's value does not change and its own text update never
        // runs; the field must still be reconciled when editing finishes.
        Monetary maximum = Fiat.fromFaceValue(400, "USD");
        robot.interact(() -> controller.setAmount(maximum));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("500");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userEdits.get(userEdits.size() - 1)).contains(Fiat.fromFaceValue(500, "USD"));
        robot.interact(() -> controller.setAmount(maximum));
        WaitForAsyncUtils.waitForFxEvents();
        userEdits.clear();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEqualTo("400.00");
        assertThat(controller.amountProperty().get()).isSameAs(maximum);
        assertThat(userEdits).isEmpty();
    }

    @Test
    void blurRendersTheAuthoritativeAmountWithoutEmittingAnEdit(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(300, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("400");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userEdits.get(userEdits.size() - 1)).contains(Fiat.fromFaceValue(400, "USD"));

        // The domain clamps the typed 400 to 500 while the field is still focused.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).as("an in-progress edit is not overwritten").isEqualTo("400");
        userEdits.clear();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).as("editing finished: show the amount used downstream").isEqualTo("500.00");
        assertThat(controller.amountProperty().get()).isEqualTo(Fiat.fromFaceValue(500, "USD"));
        assertThat(userEdits).as("rendering the authoritative amount is not a user edit").isEmpty();
    }

    @Test
    void blurCommitsTheLastTypedAmountOnceBeforeRendering(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).as("typing is an edit in progress, not a completed edit").isEmpty();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textAtCommit).as("the commit runs before the authoritative amount is rendered").containsExactly("80");
        assertThat(textField.getText()).isEqualTo("80.00");
    }

    @Test
    void aCommittedEditIsNotCommittedAgainOnALaterBlur(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));

        // The domain moves on (e.g. a slider drag), then the field is focused and left untouched.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(300, "USD")));
        robot.interact(() -> textField.requestFocus());
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).as("a consumed edit is not replayed").containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textField.getText()).isEqualTo("300.00");
    }

    @Test
    void anEmptiedFieldCommitsNothingAndRendersTheAuthoritativeAmount(FxRobot robot) {
        installCommitHandler();
        Monetary amount = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("500.00");
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        // A deletion through the control's own edit path (same TextFormatter filter as a key press).
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEmpty();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).as("an emptied field has no value to commit").isEmpty();
        assertThat(textField.getText()).as("the unchanged authoritative amount is rendered again").isEqualTo("500.00");
        assertThat(controller.amountProperty().get()).isSameAs(amount);
    }

    @Test
    void aProgrammaticAmountDoesNotOverwriteAnEmptiedFieldDuringTheEdit(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        WaitForAsyncUtils.waitForFxEvents();

        // A background change (e.g. a clamp after a price update) arrives while the field is empty.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(600, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).as("an emptied field is still an edit in progress").isEmpty();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("600.00");
    }

    @Test
    void aFieldWhoseInputWasNotAppliedIsEmptyAfterFocusLoss(FxRobot robot) {
        Monetary amount = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        // The consumer cannot apply the empty input: it keeps its amount but reports the input as not applied.
        reportEditsLikeTheTakeFlow();
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).as("the field must not show an amount the consumer does not use").isEmpty();

        // A different retained amount published later (e.g. after a price update) is still not the input.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(510, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEmpty();
    }

    @Test
    void aFieldWhoseInputWasNotAppliedStaysEmptyWhenShownAgain(FxRobot robot) {
        Monetary amount = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        reportEditsLikeTheTakeFlow();
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        WaitForAsyncUtils.waitForFxEvents();

        // A wizard step change without a blur (the Back button takes no focus): the view leaves the
        // scene, the controller deactivates, and on return the consumer publishes its amount again.
        robot.interact(() -> root.getChildren().remove(controller.getView().getRoot()));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> root.getChildren().add(0, controller.getView().getRoot()));
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).as("the retained amount is not the input").isEmpty();

        // Once the consumer applies an amount again (e.g. an input side switch), the field follows it.
        robot.interact(() -> controller.setUserInputApplied(true));
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(600, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("600.00");
    }

    @Test
    void anAmountPublishedWhileTheInputIsNotAppliedIsShownWhenItIsAppliedAgain(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();

        // A domain mutation (e.g. a slider move) reports the input as not applied while it publishes
        // the new amount, and as applied afterwards.
        robot.interact(() -> {
            controller.setUserInputApplied(false);
            controller.setAmount(Fiat.fromFaceValue(700, "USD"));
            controller.setUserInputApplied(true);
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEqualTo("700.00");
    }

    @Test
    void recoveryOntoTheRetainedAmountIsShown(FxRobot robot) {
        Monetary amount = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(amount));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        reportEditsLikeTheTakeFlow();
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEmpty();

        // The domain applies the same pair again (e.g. the slider clamps to the previous amount):
        // no new amount is published, only the input is reported as applied.
        robot.interact(() -> {
            controller.setAmount(amount);
            controller.setUserInputApplied(true);
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEqualTo("500.00");
    }

    @Test
    void unparsableTextIsClearedOnFocusLossAfterAnEarlierEmptyField(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        reportEditsLikeTheTakeFlow();
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        robot.interact(() -> textField.requestFocus());
        robot.interact(() -> textField.insertText(0, "."));
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEmpty();
    }

    @Test
    void anInputReportedAsAppliedDuringTheEditIsNotOverwritten(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> controller.setUserInputApplied(false));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("7");
        robot.interact(() -> controller.setUserInputApplied(true));
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEqualTo("7");
    }

    @Test
    void anInputReportedAsNotAppliedOutsideAnEditClearsTheField(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();

        // A domain mutation that fails (e.g. a slider move without limits) keeps the previous amount
        // but reports the input as not applied.
        robot.interact(() -> controller.setUserInputApplied(false));
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEmpty();
    }

    @Test
    void anAmountSeededAfterAnEmptyDomainStateIsNotShownWhileTheInputIsNotApplied(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            controller.setUserInputApplied(false);
            controller.setAmount(null);
            controller.setAmount(Fiat.fromFaceValue(600, "USD"));
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEmpty();
    }

    @Test
    void visitingTheFieldWithoutAnEditCommitsNothing(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> textField.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).isEmpty();
        assertThat(textField.getText()).isEqualTo("500.00");
    }

    @Test
    void aPendingEditInAnotherCurrencyIsDroppedAtCommit(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        WaitForAsyncUtils.waitForFxEvents();

        // The input side switches under the edit: the field now projects Bitcoin.
        Monetary btcAmount = Coin.asBtcFromFaceValue(0.01);
        robot.interact(() -> controller.setAmount(btcAmount));
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).as("a USD edit must not be committed as a Bitcoin amount").isEmpty();
        assertThat(controller.amountProperty().get()).isSameAs(btcAmount);
        assertThat(textField.getText()).isNotEqualTo("80");
    }

    @Test
    void aPendingEditDoesNotSurviveDeactivation(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        WaitForAsyncUtils.waitForFxEvents();

        robot.interact(() -> {
            controller.onDeactivate();
            controller.onActivate();
            otherFocusTarget.requestFocus();
        });
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userCommits).as("an edit from before the deactivation is not committed").isEmpty();
    }

    @Test
    void aProgrammaticAmountIsRenderedInAFocusedFieldUntilTheUserTypes(FxRobot robot) {
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        robot.interact(() -> textField.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();

        // The other endpoint's commit drags this one while it already has the focus.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(600, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).as("no edit in progress: the field follows the domain").isEqualTo("600.00");

        robot.interact(() -> textField.selectAll());
        robot.write("7");
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(650, "USD")));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).as("an edit in progress is not overwritten").isEqualTo("7");
    }

    @Test
    void escapeHandsBackTheRenderedAmountAtItsFullPrecision(FxRobot robot) {
        installCommitHandler();
        Monetary original = Fiat.fromFaceValue(100.1234, "USD");
        robot.interact(() -> controller.setAmount(original));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        // The consumer applied the edit live.
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(80, "USD")));
        robot.type(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(textField.getText()).isEqualTo("100.12");
        assertThat(userEdits.get(userEdits.size() - 1).orElseThrow()).isSameAs(original);

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).hasSize(1);
        assertThat(userCommits.get(0)).isSameAs(original);
        assertThat(textField.getText()).isEqualTo("100.12");
    }

    @Test
    void undoToTextWhichDoesNotParseIsAnEmptyEdit(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.type(KeyCode.ESCAPE);
        robot.interact(() -> textField.selectAll());
        robot.write("70");
        robot.interact(() -> {
            textField.undo();
            textField.undo();
        });
        WaitForAsyncUtils.waitForFxEvents();
        // Formatter renders are not in the undo history, so the second undo yields text which does not parse.
        assertThat(textField.getText()).isEqualTo("500.000.00");
        assertThat(userEdits.get(userEdits.size() - 1)).isEmpty();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).isEmpty();
        assertThat(textField.getText()).isEqualTo("500.00");
    }

    @Test
    void enterCommitsOnceAndALaterBlurDoesNotCommitAgain(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.type(KeyCode.ENTER);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textField.getText()).isEqualTo("80.00");

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).hasSize(1);
    }

    @Test
    void setTextOnTheUnfocusedFieldIsACompletedEdit(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        userEdits.clear();

        robot.interact(() -> textField.executeAccessibleAction(AccessibleAction.SET_TEXT, "80"));
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userEdits).containsExactly(Optional.of(Fiat.fromFaceValue(80, "USD")));
        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textAtCommit).containsExactly("80");
        assertThat(textField.getText()).isEqualTo("80.00");

        robot.interact(() -> textField.executeAccessibleAction(AccessibleAction.SET_TEXT, "abc"));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("80.00");
        assertThat(userCommits).hasSize(1);
    }

    @Test
    void redoAfterUndoMakesTheRedoneTextTheEdit(FxRobot robot) {
        installCommitHandler();
        Monetary original = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(original));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.interact(() -> textField.undo());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("500.00");
        assertThat(userEdits.get(userEdits.size() - 1).orElseThrow()).isSameAs(original);
        robot.interact(() -> textField.redo());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("80");
        assertThat(userEdits.get(userEdits.size() - 1)).contains(Fiat.fromFaceValue(80, "USD"));

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textField.getText()).isEqualTo("80.00");
    }

    @Test
    void setTextOnTheFocusedFieldIsACompletedEdit(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> textField.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        userEdits.clear();

        robot.interact(() -> textField.executeAccessibleAction(AccessibleAction.SET_TEXT, "80"));
        WaitForAsyncUtils.waitForFxEvents();

        assertThat(userEdits).containsExactly(Optional.of(Fiat.fromFaceValue(80, "USD")));
        assertThat(userCommits).containsExactly(Fiat.fromFaceValue(80, "USD"));
        assertThat(textField.getText()).isEqualTo("80.00");

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).as("the completed edit is not committed again").hasSize(1);
        assertThat(textField.getText()).isEqualTo("80.00");
    }

    @Test
    void escapeAfterAClearedFieldInTheTakeFlowShowsTheAmountAgain(FxRobot robot) {
        reportEditsLikeTheTakeFlow();
        Monetary amount = Fiat.fromFaceValue(500, "USD");
        robot.interact(() -> controller.setAmount(amount));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.interact(() -> textField.deleteText(0, textField.getLength()));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userEdits.get(userEdits.size() - 1)).isEmpty();

        robot.type(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("500.00");
        assertThat(userEdits.get(userEdits.size() - 1).orElseThrow()).isSameAs(amount);

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("500.00");
    }

    @Test
    void aCurrencyChangeDuringAnEditRendersTheNewAmountAtOnce(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.interact(() -> controller.setAmount(Coin.asBtcFromFaceValue(0.01)));
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("0.01000000");
        userEdits.clear();

        robot.interact(() -> otherFocusTarget.requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(userCommits).isEmpty();
        assertThat(userEdits).isEmpty();
    }

    @Test
    void undoAfterACurrencyChangeLeavesTheNewAmount(FxRobot robot) {
        installCommitHandler();
        robot.interact(() -> controller.setAmount(Fiat.fromFaceValue(500, "USD")));
        robot.interact(() -> {
            textField.requestFocus();
            textField.selectAll();
        });
        robot.write("80");
        robot.interact(() -> controller.setAmount(Coin.asBtcFromFaceValue(0.01)));
        WaitForAsyncUtils.waitForFxEvents();
        userEdits.clear();

        robot.interact(() -> textField.undo());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(textField.getText()).isEqualTo("0.01000000");
        assertThat(textField.isUndoable()).isFalse();
        assertThat(userEdits).isEmpty();
    }

    // The take consumer: an edit it cannot apply (empty or unparsable text) keeps its amount, and it
    // reports the input as not applied from within the edit.
    private void reportEditsLikeTheTakeFlow() {
        controller.setUserEditHandler(edit -> {
            userEdits.add(edit);
            controller.setUserInputApplied(edit.isPresent());
        });
    }

    // The range consumer: the commit hands the completed edit to the domain, which answers with
    // the authoritative amount through setAmount. The fixed-amount consumer installs no commit handler.
    private void installCommitHandler() {
        controller.setUserCommitHandler(amount -> {
            userCommits.add(amount);
            textAtCommit.add(textField.getText());
            controller.setAmount(amount);
        });
    }
}
