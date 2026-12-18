import { filterOccupations, foldText, OCCUPATIONS, occupationLabel } from './occupations';

describe('occupations (MEJ-14)', () => {
  it('ends with "Otra" and labels each code', () => {
    expect(OCCUPATIONS.at(-1)?.code).toBe('OTHER');
    expect(occupationLabel('HEALTH_PROFESSIONAL')).toBe('Profesional de la salud');
  });

  it('searches without accents or case, keeping the groups', () => {
    expect(foldText('  MÉCÁNICO ')).toBe('mecanico');
    const found = filterOccupations('tecnologias');
    expect(found).toHaveLength(1);
    expect(found[0].group.code).toBe('PROFESSIONALS');
    expect(found[0].options.map((option) => option.code)).toEqual(['IT_PROFESSIONAL']);
  });

  it('needs every typed word and shows the whole list without a query', () => {
    expect(filterOccupations('jubilado pensionista')[0].options[0].code).toBe('RETIRED');
    expect(filterOccupations('astronauta')).toEqual([]);
    expect(filterOccupations('').flatMap((entry) => entry.options)).toHaveLength(OCCUPATIONS.length);
  });
});
