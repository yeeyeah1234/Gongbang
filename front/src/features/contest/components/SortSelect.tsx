import { useEffect, useRef, useState } from 'react'
import { ChevronDownIcon } from '../../../components/icons/Icons'
import type { ContestSort } from '../types'

// MAIN-04 ② 정렬 옵션 3종
const SORT_OPTIONS: { value: ContestSort; label: string }[] = [
  { value: 'latest', label: '최신순' },
  { value: 'deadline', label: '마감 임박순' },
  { value: 'views', label: '조회수순' },
]

interface SortSelectProps {
  value: ContestSort
  onChange: (sort: ContestSort) => void
}

// MAIN-04 ①: 정렬 기준 버튼을 누르면 드롭다운 메뉴로 정렬 방식을 선택한다 (STYLE_GUIDE 5-7)
export function SortSelect({ value, onChange }: SortSelectProps) {
  const [open, setOpen] = useState(false)
  const containerRef = useRef<HTMLDivElement>(null)
  const currentLabel = SORT_OPTIONS.find((option) => option.value === value)?.label

  useEffect(() => {
    if (!open) return
    const handlePointerDown = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('mousedown', handlePointerDown)
    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      document.removeEventListener('keydown', handleKeyDown)
    }
  }, [open])

  const handleSelect = (sort: ContestSort) => {
    onChange(sort)
    setOpen(false)
  }

  return (
    <div ref={containerRef} className="relative self-end md:self-auto">
      <button
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label="정렬 기준"
        onClick={() => setOpen((prev) => !prev)}
        className="flex h-11 w-39 shrink-0 cursor-pointer items-center justify-between rounded-full border border-line-strong bg-surface px-5 text-body hover:bg-bg"
      >
        {currentLabel}
        <ChevronDownIcon className={`size-5 transition-transform ${open ? 'rotate-180' : ''}`} />
      </button>

      {open && (
        <ul
          role="listbox"
          aria-label="정렬 기준 선택"
          className="absolute right-0 z-20 mt-2 w-44 rounded-popover border border-line bg-surface py-2 shadow-pop"
        >
          {SORT_OPTIONS.map((option) => {
            const isSelected = option.value === value
            return (
              <li key={option.value} role="none">
                <button
                  type="button"
                  role="option"
                  aria-selected={isSelected}
                  onClick={() => handleSelect(option.value)}
                  className={`flex h-11 w-full cursor-pointer items-center px-4 text-left text-body ${
                    isSelected ? 'bg-primary-soft font-bold text-primary' : 'text-text hover:bg-bg'
                  }`}
                >
                  {option.label}
                </button>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
