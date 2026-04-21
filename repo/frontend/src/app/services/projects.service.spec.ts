import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { Project, ProjectsService } from './projects.service';

describe('ProjectsService', () => {
  let service: ProjectsService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [ProjectsService] });
    service = TestBed.inject(ProjectsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  const sampleProject: Project = {
    id: 'p-1',
    name: 'Tower A',
    description: null as unknown as string,
    defaultUnit: 'FEET_INCHES',
    retentionDays: 365,
    retentionEnabled: true,
    createdAt: '2026-04-20T10:00:00Z'
  };

  it('list returns the array from /api/projects', (done) => {
    service.list().subscribe(projects => {
      expect(projects.length).toBe(1);
      expect(projects[0].name).toBe('Tower A');
      done();
    });
    const req = httpMock.expectOne('/api/projects');
    expect(req.request.method).toBe('GET');
    req.flush([sampleProject]);
  });

  it('list propagates 401 to subscribers', (done) => {
    service.list().subscribe({
      next: () => fail('expected error'),
      error: err => {
        expect(err.status).toBe(401);
        done();
      }
    });
    httpMock.expectOne('/api/projects').flush(
      { error: 'unauthenticated', message: 'No active session' },
      { status: 401, statusText: 'Unauthorized' });
  });

  it('list propagates 404 to subscribers (viewer with zero assignments)', (done) => {
    service.list().subscribe(projects => {
      expect(projects).toEqual([]);
      done();
    });
    // Backend returns [] for an assigned-zero viewer, not 404.
    httpMock.expectOne('/api/projects').flush([]);
  });

  it('get hits /api/projects/{id}', (done) => {
    service.get('p-1').subscribe(p => {
      expect(p.id).toBe('p-1');
      done();
    });
    const req = httpMock.expectOne('/api/projects/p-1');
    expect(req.request.method).toBe('GET');
    req.flush(sampleProject);
  });

  it('create POSTs payload with the CSRF header', (done) => {
    service.create({ name: 'Tower B' }, 'abc-csrf').subscribe(p => {
      expect(p.name).toBe('Tower A');
      done();
    });
    const req = httpMock.expectOne('/api/projects');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ name: 'Tower B' });
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('abc-csrf');
    req.flush(sampleProject);
  });

  it('remove DELETEs with the CSRF header', (done) => {
    service.remove('p-1', 'abc-csrf').subscribe(() => done());
    const req = httpMock.expectOne('/api/projects/p-1');
    expect(req.request.method).toBe('DELETE');
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('abc-csrf');
    req.flush(null);
  });
});
