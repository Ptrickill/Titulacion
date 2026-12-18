import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { AllowedCharsDirective } from './allowed-chars';

@Component({
  imports: [ReactiveFormsModule, AllowedCharsDirective],
  template: `
    <input class="name" appAllowedChars="letters" [formControl]="name" />
    <input class="digits" appAllowedChars="digits" [formControl]="digits" />
  `,
})
class Host {
  readonly name = new FormControl('', { nonNullable: true });
  readonly digits = new FormControl('', { nonNullable: true });
}

describe('AllowedCharsDirective (MEJ-14)', () => {
  function create() {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      host: fixture.componentInstance,
      name: element.querySelector<HTMLInputElement>('input.name')!,
      digits: element.querySelector<HTMLInputElement>('input.digits')!,
    };
  }

  function typing(input: HTMLInputElement, data: string, isComposing = false): boolean {
    const event = new InputEvent('beforeinput', {
      data,
      inputType: 'insertText',
      isComposing,
      cancelable: true,
    });
    return input.dispatchEvent(event);
  }

  function paste(input: HTMLInputElement, text: string): boolean {
    const event = new Event('paste', { cancelable: true }) as ClipboardEvent;
    Object.defineProperty(event, 'clipboardData', { value: { getData: () => text } });
    return input.dispatchEvent(event);
  }

  it('lets a name receive Latin letters and its separators, never digits or symbols', () => {
    const { name } = create();
    for (const char of ['a', 'Ñ', 'é', ' ', "'", '’', '-']) {
      expect(typing(name, char)).toBe(true);
    }
    for (const char of ['1', '@', '.', 'Ж']) {
      expect(typing(name, char)).toBe(false);
    }
  });

  it('never interrupts the composition of an accent', () => {
    const { name } = create();
    expect(typing(name, '´', true)).toBe(true);
  });

  it('keeps only the digits of the national ID and the phone', () => {
    const { digits } = create();
    expect(typing(digits, '7')).toBe(true);
    expect(typing(digits, 'a')).toBe(false);
  });

  it('pastes only the allowed characters', () => {
    const { host, name, digits } = create();
    expect(paste(digits, '099 123-4567')).toBe(false);
    expect(host.digits.value).toBe('0991234567');
    expect(paste(name, 'Ana2 María')).toBe(false);
    expect(host.name.value).toBe('Ana María');
    expect(paste(name, 'Rosa')).toBe(true);
  });
});
