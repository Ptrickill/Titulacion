import { createAddressForm } from './address-fields';

describe('address rules (MEJ-14)', () => {
  const valid = {
    provinceCode: '17',
    cantonCode: '1701',
    parishCode: '170156',
    mainStreet: 'Av. Ilaló',
    streetNumber: 'N12-34',
    crossStreet: 'Río Pita',
    reference: 'Frente al parque',
  };

  it('accepts a complete address with a number like N12-34 or S/N, or none', () => {
    expect(createAddressForm(valid).valid).toBe(true);
    expect(createAddressForm({ ...valid, streetNumber: 'S/N' }).valid).toBe(true);
    expect(createAddressForm({ ...valid, streetNumber: '' }).valid).toBe(true);
  });

  it('asks for streets of 3 to 100 characters and a reference of 2 to 100', () => {
    expect(createAddressForm({ ...valid, mainStreet: 'Av' }).controls.mainStreet.errors).toEqual({
      length: true,
    });
    expect(createAddressForm({ ...valid, crossStreet: 'x'.repeat(101) }).controls.crossStreet.errors).toEqual({
      length: true,
    });
    expect(createAddressForm({ ...valid, reference: ' X ' }).controls.reference.errors).toEqual({
      length: true,
    });
  });

  it('asks for a number of up to 15 letters, digits, hyphens or slashes', () => {
    expect(createAddressForm({ ...valid, streetNumber: 'N12#34' }).controls.streetNumber.errors).toEqual({
      streetNumber: true,
    });
    expect(
      createAddressForm({ ...valid, streetNumber: 'N12-34-56-78-90A' }).controls.streetNumber.errors,
    ).toEqual({ numberLength: true });
  });
});
