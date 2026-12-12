import { Directive, ElementRef, HostListener, inject, input } from '@angular/core';

/** What a field accepts while typing (MEJ-14). */
export type AllowedChars = 'letters' | 'digits' | 'alphanumeric';

/** The characters each kind keeps: Latin letters with the separators of a name, digits, or ASCII letters and digits. */
const KEPT: Record<AllowedChars, RegExp> = {
  letters: /[\p{Script=Latin}\p{M} '’-]/u,
  digits: /[0-9]/,
  alphanumeric: /[A-Za-z0-9]/,
};

/**
 * Filters the keystrokes of a field so it never receives characters its rule rejects (MEJ-14): `letters` for first
 * names and last names (Latin letters, spaces, apostrophe and hyphen), `digits` for the national ID and the phone, and `alphanumeric` (MEJ-15) for the passport number.
 * It filters typing (`beforeinput`) and pasting (the pasted text keeps only the allowed characters). Text composed
 * with an input method (dead keys, accents on mobile keyboards) is never interrupted: the form validator still checks
 * the final value, and the backend checks it again.
 */
@Directive({ selector: 'input[appAllowedChars]' })
export class AllowedCharsDirective {
  readonly appAllowedChars = input.required<AllowedChars>();

  private readonly input = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;

  @HostListener('beforeinput', ['$event'])
  protected onBeforeInput(event: InputEvent): void {
    if (event.isComposing || event.inputType === 'insertCompositionText' || !event.data) {
      return;
    }
    if (event.inputType.startsWith('insert') && !this.allows(event.data)) {
      event.preventDefault();
    }
  }

  @HostListener('paste', ['$event'])
  protected onPaste(event: ClipboardEvent): void {
    const pasted = event.clipboardData?.getData('text') ?? '';
    const kept = this.keep(pasted);
    if (kept === pasted) {
      return;
    }
    event.preventDefault();
    const start = this.input.selectionStart ?? this.input.value.length;
    const end = this.input.selectionEnd ?? start;
    this.input.setRangeText(kept, start, end, 'end');
    this.input.dispatchEvent(new Event('input', { bubbles: true }));
  }

  private allows(text: string): boolean {
    return this.keep(text) === text;
  }

  /** Only the allowed characters of the text, in order (a pasted line break becomes a space in a name). */
  private keep(text: string): string {
    const rule = KEPT[this.appAllowedChars()];
    const source = this.appAllowedChars() === 'letters' ? text.replace(/\s/g, ' ') : text;
    return Array.from(source)
      .filter((char) => rule.test(char))
      .join('');
  }
}
