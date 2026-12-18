import { TextFieldModule } from '@angular/cdk/text-field';
import { Component, inject, input, OnInit, output } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { SECTION_MAX_LENGTH, SUMMARY_SECTIONS, SummarySections } from './ai-summary-api';

/**
 * The five sections of a pending AI summary as editable plain text (HU-17, D108): the author corrects them before
 * approving. Emits the edited sections, trimmed; the page confirms and approves.
 */
@Component({
  selector: 'app-summary-editor',
  imports: [
    ReactiveFormsModule,
    TextFieldModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
  ],
  templateUrl: './summary-editor.html',
  styleUrl: './summary-editor.scss',
})
export class SummaryEditor implements OnInit {
  readonly sections = input.required<SummarySections>();
  readonly saving = input(false);
  readonly saved = output<SummarySections>();
  readonly cancelled = output<void>();

  protected readonly maxLength = SECTION_MAX_LENGTH;
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly text = () => ['', [Validators.required, Validators.maxLength(SECTION_MAX_LENGTH)]];
  protected readonly form = this.fb.group({
    painEvolution: this.text(),
    treatmentResponse: this.text(),
    interventions: this.text(),
    attendance: this.text(),
    pointsToReview: this.text(),
  });
  protected readonly sectionList = SUMMARY_SECTIONS;

  ngOnInit(): void {
    this.form.setValue({ ...this.sections() });
  }

  protected submit(): void {
    // Only spaces is not a section (the API rejects it too)
    for (const control of Object.values(this.form.controls)) {
      if (!control.value.trim()) {
        control.setValue('');
      }
    }
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    this.saved.emit({
      painEvolution: value.painEvolution.trim(),
      treatmentResponse: value.treatmentResponse.trim(),
      interventions: value.interventions.trim(),
      attendance: value.attendance.trim(),
      pointsToReview: value.pointsToReview.trim(),
    });
  }
}
