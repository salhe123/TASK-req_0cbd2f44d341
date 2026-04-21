import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { FormsModule } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { ProjectsListComponent } from './projects-list.component';
import { Project, ProjectsService } from '../../services/projects.service';
import { AuthService } from '../../services/auth.service';
import { CommonModule } from '@angular/common';

describe('ProjectsListComponent', () => {
  let fixture: ComponentFixture<ProjectsListComponent>;
  let component: ProjectsListComponent;
  let httpMock: HttpTestingController;

  const sample: Project[] = [
    { id: 'p-1', name: 'Tower A', defaultUnit: 'FEET_INCHES', retentionDays: 365, retentionEnabled: true, createdAt: 'now' },
    { id: 'p-2', name: 'Tower B', defaultUnit: 'METRIC_MM',   retentionDays: 180, retentionEnabled: true, createdAt: 'now' }
  ];

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [HttpClientTestingModule, CommonModule, FormsModule, RouterTestingModule],
      declarations: [ProjectsListComponent],
      providers: [ProjectsService, AuthService]
    }).compileComponents();
    fixture = TestBed.createComponent(ProjectsListComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('renders loading state before the request completes', () => {
    fixture.detectChanges(); // triggers ngOnInit
    expect(fixture.debugElement.query(By.css('[data-testid="projects-loading"]'))).not.toBeNull();
    httpMock.expectOne('/api/projects').flush([]);
  });

  it('renders the list with one <li> per project on 200', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/projects').flush(sample);
    tick();
    fixture.detectChanges();

    // Flush drawings requests triggered by loadDrawings()
    httpMock.expectOne('/api/projects/p-1/drawings').flush([]);
    httpMock.expectOne('/api/projects/p-2/drawings').flush([]);
    tick(); fixture.detectChanges();

    const items = fixture.debugElement.queryAll(By.css('[data-testid="projects-list"] > li'));
    expect(items.length).toBe(2);
    expect(items[0].nativeElement.getAttribute('data-project-id')).toBe('p-1');
    expect((items[0].nativeElement as HTMLElement).textContent).toContain('Tower A');
    expect((items[1].nativeElement as HTMLElement).textContent).toContain('Tower B');
  }));

  it('shows empty-state copy when the backend returns an empty array', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/projects').flush([]);
    tick();
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="projects-empty"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="projects-list"]'))).toBeNull();
  }));

  it('shows session-expired copy on HTTP 401 (unauthenticated)', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/projects').flush(
      { error: 'unauthenticated', message: 'No session' },
      { status: 401, statusText: 'Unauthorized' });
    tick();
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="projects-auth-error"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="projects-error"]'))).toBeNull();
  }));

  it('shows generic error copy for 500-class failures', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/projects').flush('boom',
      { status: 500, statusText: 'Server Error' });
    tick();
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="projects-error"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="projects-auth-error"]'))).toBeNull();
  }));

  it('reload() re-fetches and swaps state back to ok', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/projects').flush('boom', { status: 500, statusText: 'err' });
    tick(); fixture.detectChanges();
    expect(component.state).toBe('error');

    component.reload();
    fixture.detectChanges();
    expect(component.state).toBe('loading');
    httpMock.expectOne('/api/projects').flush(sample);
    tick(); fixture.detectChanges();
    httpMock.expectOne('/api/projects/p-1/drawings').flush([]);
    httpMock.expectOne('/api/projects/p-2/drawings').flush([]);
    tick(); fixture.detectChanges();
    expect(component.state).toBe('ok');
    expect(component.projects.length).toBe(2);
  }));
});
